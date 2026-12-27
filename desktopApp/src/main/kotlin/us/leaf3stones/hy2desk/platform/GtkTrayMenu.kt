package us.leaf3stones.hy2desk.platform

import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.NativeLong
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import javax.swing.SwingUtilities
import us.leaf3stones.hy2desk.AppPaths
import us.leaf3stones.hy2desk.quiet
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Linux tray menu rendered as a real GTK3 menu (Adwaita look under GNOME)
 * instead of AWT's motif-like XPopupMenuPeer. All GTK calls happen on one
 * dedicated thread; AWT mouse events enqueue show requests and GTK callbacks
 * post the chosen action back to the Swing EDT.
 */
object GtkTrayMenu {
    private interface Gtk3 : Library {
        fun gtk_init_check(argc: Pointer, argv: Pointer): Int
        fun gtk_menu_new(): Pointer
        fun gtk_menu_item_new_with_label(label: String): Pointer
        fun gtk_check_menu_item_new_with_label(label: String): Pointer
        fun gtk_check_menu_item_set_active(item: Pointer, active: Int)
        fun gtk_separator_menu_item_new(): Pointer
        fun gtk_menu_shell_append(menuShell: Pointer, child: Pointer)
        fun gtk_menu_item_set_submenu(menuItem: Pointer, submenu: Pointer)
        fun gtk_widget_set_sensitive(widget: Pointer, sensitive: Int)
        fun gtk_widget_show_all(widget: Pointer)
        fun gtk_widget_destroy(widget: Pointer)
        fun gtk_menu_popup(
            menu: Pointer,
            parentMenuShell: Pointer?,
            parentMenuItem: Pointer?,
            positionFunc: MenuPositionFunc?,
            data: Pointer?,
            button: Int,
            activateTime: Int,
        )
        fun gtk_events_pending(): Int
        fun gtk_main_iteration_do(blocking: Int): Int
    }

    private interface Gdk3 : Library {
        fun gdk_set_allowed_backends(backends: String)
    }

    private interface GObject2 : Library {
        fun g_signal_connect_data(
            instance: Pointer,
            detailedSignal: String,
            handler: Callback,
            data: Pointer?,
            destroyData: Pointer?,
            connectFlags: Int,
        ): NativeLong
    }

    private interface ActivateSignal : Callback {
        fun invoke(instance: Pointer?, userData: Pointer?)
    }

    private interface MenuPositionFunc : Callback {
        fun invoke(
            menu: Pointer?,
            x: IntByReference?,
            y: IntByReference?,
            pushIn: IntByReference?,
            data: Pointer?,
        )
    }

    private data class MenuRequest(
        val entries: List<TrayEntry>,
        val anchorX: Int,
        val anchorY: Int,
        val onCommand: (TrayCommand) -> Unit,
        val onSelectProfile: (String) -> Unit,
    )

    private val ready = CountDownLatch(1)

    @Volatile
    private var available = false

    private val queue = LinkedBlockingQueue<MenuRequest>()

    /** Keep JNA callback objects reachable while their GTK menu can emit signals. */
    private var activeCallbacks: List<ActivateSignal> = emptyList()
    private var activePosition: MenuPositionFunc? = null

    private inline fun <reified T : Library> load(name: String): T? = try {
        Native.load(name, T::class.java)
    } catch (_: Throwable) {
        null
    }

    init {
        Thread({ runGtk() }, "hy2desk-gtk-menu").apply {
            isDaemon = true
            start()
        }
    }

    /** Wait for GTK initialization on the menu thread; false means use AWT fallback. */
    fun isAvailable(): Boolean {
        try {
            ready.await(4, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        return available
    }

    fun show(
        entries: List<TrayEntry>,
        anchorX: Int,
        anchorY: Int,
        onCommand: (TrayCommand) -> Unit,
        onSelectProfile: (String) -> Unit,
    ) {
        if (!available) return
        queue.clear()
        queue.offer(MenuRequest(entries, anchorX, anchorY, onCommand, onSelectProfile))
    }

    private fun initGtk(gtk: Gtk3): Boolean {
        val gdk = load<Gdk3>("libgdk-3.so.0")
        try {
            gdk?.gdk_set_allowed_backends("x11")
        } catch (_: Throwable) {
            // Older/non-X11 systems can still try their default backend.
        }
        val argc = IntByReference(0)
        val argv = PointerByReference(null)
        return try {
            gtk.gtk_init_check(argc.pointer, argv.pointer) != 0
        } catch (_: Throwable) {
            false
        }
    }

    private fun runGtk() {
        val gtk = load<Gtk3>("libgtk-3.so.0")
        val gobj = load<GObject2>("libgobject-2.0.so.0")
        if (gtk == null || gobj == null) {
            ready.countDown()
            return
        }
        if (!initGtk(gtk)) {
            ready.countDown()
            return
        }
        available = true
        ready.countDown()
        var currentMenu: Pointer? = null
        while (true) {
            val request = queue.poll()
            if (request != null) {
                currentMenu?.let { old -> quiet { gtk.gtk_widget_destroy(old) } }
                val newCallbacks = ArrayList<ActivateSignal>()
                val menu = gtk.gtk_menu_new()
                appendEntries(gtk, gobj, menu, request, newCallbacks)
                gtk.gtk_widget_show_all(menu)
                val position = object : MenuPositionFunc {
                    override fun invoke(
                        menu: Pointer?,
                        x: IntByReference?,
                        y: IntByReference?,
                        pushIn: IntByReference?,
                        data: Pointer?,
                    ) {
                        x?.value = request.anchorX
                        y?.value = request.anchorY
                        // 0 lets GTK clamp to the workarea without scrolling arrows
                        pushIn?.value = 0
                    }
                }
                activePosition = position
                gtk.gtk_menu_popup(menu, null, null, position, null, 3, 0)
                currentMenu = menu
                activeCallbacks = newCallbacks
            }
            while (gtk.gtk_events_pending() != 0) {
                gtk.gtk_main_iteration_do(0)
            }
            try {
                Thread.sleep(10)
            } catch (_: InterruptedException) {
                return
            }
        }
    }

    private fun appendEntries(
        gtk: Gtk3,
        gobj: GObject2,
        shell: Pointer,
        request: MenuRequest,
        callbacks: MutableList<ActivateSignal>,
    ) {
        for (entry in request.entries) {
            when (entry) {
                is TrayEntry.Header -> {
                    val item = gtk.gtk_menu_item_new_with_label(entry.text)
                    gtk.gtk_widget_set_sensitive(item, 0)
                    gtk.gtk_menu_shell_append(shell, item)
                }
                is TrayEntry.Item -> {
                    val item = gtk.gtk_menu_item_new_with_label(entry.label)
                    val command = entry.command
                    gtk.gtk_widget_set_sensitive(item, if (entry.enabled && command != null) 1 else 0)
                    if (command != null) {
                        val handler = object : ActivateSignal {
                            override fun invoke(instance: Pointer?, userData: Pointer?) {
                                SwingUtilities.invokeLater { request.onCommand(command) }
                            }
                        }
                        gobj.g_signal_connect_data(item, "activate", handler, null, null, 0)
                        callbacks += handler
                    }
                    gtk.gtk_menu_shell_append(shell, item)
                }
                is TrayEntry.ProfileItem -> {
                    val item = gtk.gtk_check_menu_item_new_with_label(entry.label)
                    gtk.gtk_check_menu_item_set_active(item, if (entry.checked) 1 else 0)
                    val id = entry.id
                    val handler = object : ActivateSignal {
                        override fun invoke(instance: Pointer?, userData: Pointer?) {
                            SwingUtilities.invokeLater { request.onSelectProfile(id) }
                        }
                    }
                    gobj.g_signal_connect_data(item, "activate", handler, null, null, 0)
                    callbacks += handler
                    gtk.gtk_menu_shell_append(shell, item)
                }
                is TrayEntry.Submenu -> {
                    val item = gtk.gtk_menu_item_new_with_label(entry.label)
                    gtk.gtk_widget_set_sensitive(item, if (entry.enabled) 1 else 0)
                    val submenu = gtk.gtk_menu_new()
                    appendEntries(gtk, gobj, submenu, request.copy(entries = entry.items), callbacks)
                    gtk.gtk_menu_item_set_submenu(item, submenu)
                    gtk.gtk_menu_shell_append(shell, item)
                }
                TrayEntry.Separator -> {
                    val separator = gtk.gtk_separator_menu_item_new()
                    gtk.gtk_menu_shell_append(shell, separator)
                }
            }
        }
    }
}
