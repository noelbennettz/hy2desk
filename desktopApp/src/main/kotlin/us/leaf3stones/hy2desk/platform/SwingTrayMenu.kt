package us.leaf3stones.hy2desk.platform

import javax.swing.JComponent
import javax.swing.JWindow
import javax.swing.SwingUtilities
import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.i18n.Translator
import java.awt.BorderLayout
import java.awt.Color
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Font
import java.awt.FontMetrics
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.RenderingHints
import java.awt.Window
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent

/**
 * The tray popup: a small transparent JWindow painted on one canvas. Using a
 * plain AWT window with a Swing mouse listener gives reliable clicks on every
 * desktop, and per-pixel transparency lets the card have real rounded corners
 * and a soft shadow like the app mockup.
 */
object SwingTrayMenu {
    private const val MENU_WIDTH = 264
    private const val PAD = 6
    private const val HEADER_H = 34
    private const val ITEM_H = 36
    private const val DIVIDER_H = 9
    private const val MARGIN = 8
    private const val RADIUS = 16
    private val busyColor = Color(0xF3, 0xB5, 0x62)

    private var current: JWindow? = null

    private data class Palette(
        val bg: Color,
        val border: Color,
        val fg: Color,
        val muted: Color,
        val hover: Color,
        val hiBg: Color,
        val hiFg: Color,
        val danger: Color,
        val disabled: Color,
        val divider: Color,
    ) {
        companion object {
            fun of(theme: String): Palette = if (theme == "light") {
                Palette(
                    bg = Color(0xFF, 0xFF, 0xFF),
                    border = Color(0xD3, 0xDC, 0xE4),
                    fg = Color(0x17, 0x21, 0x2B),
                    muted = Color(0x5A, 0x6A, 0x79),
                    hover = Color(0xEE, 0xF3, 0xF8),
                    hiBg = Color(0xD5, 0xE2, 0xF1),
                    hiFg = Color(0x1B, 0x2A, 0x38),
                    danger = Color(0xA3, 0x3A, 0x34),
                    disabled = Color(0xA0, 0xAE, 0xBC),
                    divider = Color(0xE2, 0xE9, 0xEF),
                )
            } else {
                Palette(
                    bg = Color(0x1F, 0x28, 0x33),
                    border = Color(0x3A, 0x4A, 0x5A),
                    fg = Color(0xDD, 0xE6, 0xEF),
                    muted = Color(0x93, 0xA4, 0xB3),
                    hover = Color(0x2C, 0x39, 0x46),
                    hiBg = Color(0x4D, 0x6F, 0x8E),
                    hiFg = Color(0xEA, 0xF2, 0xFB),
                    danger = Color(0xF2, 0xB8, 0xB5),
                    disabled = Color(0x6B, 0x7C, 0x8D),
                    divider = Color(0x33, 0x43, 0x53),
                )
            }
        }
    }

    private sealed interface Element {
        val height: Int

        data class Header(val text: String, val dot: Color) : Element {
            override val height: Int get() = HEADER_H
        }

        data object Divider : Element {
            override val height: Int get() = DIVIDER_H
        }

        data class Item(
            val label: String,
            val trailing: String? = null,
            val enabled: Boolean = true,
            val highlighted: Boolean = false,
            val danger: Boolean = false,
            val bold: Boolean = false,
            val action: (() -> Unit)? = null,
        ) : Element {
            override val height: Int get() = ITEM_H
        }
    }

    private class Actions(
        val onConnect: () -> Unit,
        val onDisconnect: () -> Unit,
        val onSelectProfile: (String) -> Unit,
        val onOpen: () -> Unit,
        val onSettings: () -> Unit,
        val onQuit: () -> Unit,
    )

    fun showForTray(
        anchor: Point,
        state: TunnelState,
        activeName: String,
        profiles: List<Profile>,
        selectedId: String?,
        s: Translator,
        theme: String,
        onConnect: () -> Unit,
        onDisconnect: () -> Unit,
        onSelectProfile: (String) -> Unit,
        onOpen: () -> Unit,
        onSettings: () -> Unit,
        onQuit: () -> Unit,
    ) {
        val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val x = (anchor.x - MENU_WIDTH + 24).coerceIn(bounds.x + 4, bounds.x + bounds.width - MENU_WIDTH - 4)
        val y = (anchor.y + 14).coerceIn(bounds.y + 4, bounds.y + bounds.height - 320)
        val actions = Actions(onConnect, onDisconnect, onSelectProfile, onOpen, onSettings, onQuit)
        SwingUtilities.invokeLater {
            showMain(Point(x, y), state, activeName, profiles, selectedId, s, Palette.of(theme), actions)
        }
    }

    private fun showMain(
        origin: Point,
        state: TunnelState,
        activeName: String,
        profiles: List<Profile>,
        selectedId: String?,
        s: Translator,
        p: Palette,
        actions: Actions,
    ) {
        val dotColor = when (state) {
            is TunnelState.Connected -> Color(0x7D, 0xDF, 0xB0)
            is TunnelState.Connecting, is TunnelState.Disconnecting -> busyColor
            is TunnelState.Error -> Color(0xF2, 0xB8, 0xB5)
            else -> Color(0x8B, 0x9A, 0xA8)
        }
        val header = when (state) {
            is TunnelState.Connected -> s.t("tray_connected", activeName)
            is TunnelState.Connecting -> s["tray_connecting"]
            is TunnelState.Error -> s["tray_error"]
            else -> s["status_idle"]
        }
        val busy = state is TunnelState.Connected ||
            state is TunnelState.Connecting || state is TunnelState.Disconnecting
        val elements = buildList<Element> {
            add(Element.Header(header, dotColor))
            add(Element.Divider)
            if (busy) {
                add(Element.Item(s["tray_disconnect"], highlighted = true, action = actions.onDisconnect))
            } else {
                add(Element.Item(s["tray_connect"], enabled = profiles.isNotEmpty(), action = actions.onConnect))
            }
            add(
                Element.Item(
                    s["tray_switch_profile"],
                    trailing = "›",
                    enabled = profiles.isNotEmpty(),
                    action = {
                        showProfiles(origin, state, activeName, profiles, selectedId, s, p, actions) {
                            showMain(origin, state, activeName, profiles, selectedId, s, p, actions)
                        }
                    },
                ),
            )
            add(Element.Divider)
            add(Element.Item(s["tray_open"], action = actions.onOpen))
            add(Element.Item(s["tray_settings"], action = actions.onSettings))
            add(Element.Divider)
            add(Element.Item(s["tray_quit"], danger = true, action = actions.onQuit))
        }
        showPopup(elements, p, origin)
    }

    private fun showProfiles(
        origin: Point,
        state: TunnelState,
        activeName: String,
        profiles: List<Profile>,
        selectedId: String?,
        s: Translator,
        p: Palette,
        actions: Actions,
        onBack: () -> Unit,
    ) {
        val elements = buildList<Element> {
            add(Element.Item("‹  " + s["tray_switch_profile"], bold = true, action = onBack))
            add(Element.Divider)
            if (profiles.isEmpty()) {
                add(Element.Item(s["empty_profiles"], enabled = false))
            } else {
                profiles.forEach { profile ->
                    val prefix = if (profile.id == selectedId) "✓  " else "     "
                    add(Element.Item(prefix + profile.name, action = { actions.onSelectProfile(profile.id) }))
                }
            }
        }
        showPopup(elements, p, origin)
    }

    private fun hide() {
        current?.let { window -> runCatching { window.isVisible = false; window.dispose() } }
        current = null
    }

    private fun showPopup(elements: List<Element>, p: Palette, origin: Point) {
        hide()
        val canvas = MenuCanvas(elements, p) { action ->
            hide()
            action?.invoke()
        }
        val window = JWindow()
        window.type = Window.Type.UTILITY
        window.background = Color(0, 0, 0, 0)
        window.isAlwaysOnTop = true
        window.setFocusableWindowState(true)
        window.contentPane.background = Color(0, 0, 0, 0)
        window.contentPane.layout = BorderLayout()
        window.contentPane.add(canvas, BorderLayout.CENTER)
        window.pack()
        window.setLocation(origin.x - MARGIN, origin.y - MARGIN)
        val shownAt = System.currentTimeMillis()
        window.addWindowFocusListener(object : WindowAdapter() {
            override fun windowLostFocus(e: WindowEvent?) {
                if (System.currentTimeMillis() - shownAt > 300) hide()
            }
        })
        window.isVisible = true
        try {
            window.toFront()
            window.requestFocus()
        } catch (_: Exception) {
        }
        current = window
    }

    private fun ellipsize(text: String, fm: FontMetrics, maxWidth: Int): String {
        if (fm.stringWidth(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && fm.stringWidth(text.substring(0, end) + "…") > maxWidth) end--
        return text.substring(0, end) + "…"
    }

    private class MenuCanvas(
        private val elements: List<Element>,
        private val p: Palette,
        private val onClick: (action: (() -> Unit)?) -> Unit,
    ) : JComponent() {
        private val tops = IntArray(elements.size)
        private var hover = -1
        private val menuHeight: Int
        private val cardWidth = MENU_WIDTH
        private val cardHeight: Int

        init {
            var y = MARGIN + PAD
            elements.forEachIndexed { index, element ->
                tops[index] = y
                y += element.height
            }
            menuHeight = y + PAD + MARGIN
            cardHeight = menuHeight - MARGIN * 2
            preferredSize = Dimension(MENU_WIDTH + MARGIN * 2, menuHeight)
            minimumSize = preferredSize
            maximumSize = preferredSize
            isOpaque = false
            addMouseListener(object : MouseAdapter() {
                override fun mouseEntered(e: MouseEvent) {
                    updateHover(e)
                }

                override fun mouseExited(e: MouseEvent) {
                    if (hover != -1) {
                        hover = -1
                        repaint()
                    }
                }

                override fun mouseClicked(e: MouseEvent) {
                    if (!SwingUtilities.isLeftMouseButton(e)) return
                    val index = rowAt(e.y)
                    if (index < 0) return
                    val row = elements[index] as? Element.Item ?: return
                    if (!row.enabled) return
                    if (row.action == null) return
                    onClick(row.action)
                }
            })
            addMouseMotionListener(object : java.awt.event.MouseMotionAdapter() {
                override fun mouseMoved(e: MouseEvent) {
                    updateHover(e)
                }

                override fun mouseDragged(e: MouseEvent) {
                    updateHover(e)
                }
            })
        }

        private fun rowAt(y: Int): Int {
            for (index in elements.indices) {
                val element = elements[index]
                if (y in tops[index] until (tops[index] + element.height)) return index
            }
            return -1
        }

        private fun updateHover(e: MouseEvent) {
            val index = rowAt(e.y)
            if (index != hover) {
                hover = index
                val row = elements.getOrNull(index) as? Element.Item
                val overClickable = row != null && row.enabled && row.action != null
                cursor = if (overClickable) {
                    Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
                } else {
                    Cursor.getDefaultCursor()
                }
                repaint()
            }
        }

        override fun paintComponent(g: Graphics) {
            val g2 = g.create() as Graphics2D
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
            // Soft shadow around the card; the window is per-pixel transparent.
            g2.color = Color(0, 0, 0, 22)
            g2.fillRoundRect(MARGIN - 2, MARGIN + 1, cardWidth + 4, cardHeight + 3, RADIUS + 6, RADIUS + 6)
            g2.color = Color(0, 0, 0, 36)
            g2.fillRoundRect(MARGIN, MARGIN + 2, cardWidth, cardHeight, RADIUS, RADIUS)
            g2.color = p.bg
            g2.fillRoundRect(MARGIN, MARGIN, cardWidth, cardHeight, RADIUS, RADIUS)
            g2.color = p.border
            g2.drawRoundRect(MARGIN, MARGIN, cardWidth - 1, cardHeight - 1, RADIUS, RADIUS)
            elements.forEachIndexed { index, element ->
                val y = tops[index]
                when (element) {
                    is Element.Header -> paintHeader(g2, element, y)
                    is Element.Divider -> {
                        g2.color = p.divider
                        val lineY = y + element.height / 2
                        g2.drawLine(MARGIN + PAD + 4, lineY, MARGIN + cardWidth - PAD - 4, lineY)
                    }
                    is Element.Item -> paintItem(g2, element, y, index == hover)
                }
            }
            g2.dispose()
        }

        private fun paintHeader(g2: Graphics2D, header: Element.Header, y: Int) {
            val left = MARGIN + PAD
            g2.color = header.dot
            g2.fillOval(left + 10, y + (HEADER_H - 8) / 2, 8, 8)
            g2.font = Font(Font.SANS_SERIF, Font.BOLD, 13)
            g2.color = p.fg
            val fm = g2.fontMetrics
            val text = ellipsize(header.text, fm, cardWidth - PAD * 2 - 26 - 10)
            g2.drawString(text, left + 26, y + (HEADER_H - fm.height) / 2 + fm.ascent)
        }

        private fun paintItem(g2: Graphics2D, item: Element.Item, y: Int, hovered: Boolean) {
            val left = MARGIN + PAD
            val innerWidth = cardWidth - PAD * 2
            val background = when {
                !item.enabled -> null
                item.highlighted -> p.hiBg
                hovered -> p.hover
                else -> null
            }
            if (background != null) {
                g2.color = background
                g2.fillRoundRect(left, y + 1, innerWidth, ITEM_H - 2, 10, 10)
            }
            g2.font = Font(Font.SANS_SERIF, if (item.bold || item.highlighted) Font.BOLD else Font.PLAIN, 13)
            g2.color = when {
                !item.enabled -> p.disabled
                item.danger -> p.danger
                item.highlighted -> p.hiFg
                else -> p.fg
            }
            val fm = g2.fontMetrics
            val baseline = y + (ITEM_H - fm.height) / 2 + fm.ascent
            val reserve = if (item.trailing != null) 18 else 0
            g2.drawString(ellipsize(item.label, fm, innerWidth - 20 - reserve), left + 10, baseline)
            item.trailing?.let { trailing ->
                g2.drawString(trailing, left + innerWidth - 10 - fm.stringWidth(trailing), baseline)
            }
        }
    }
}
