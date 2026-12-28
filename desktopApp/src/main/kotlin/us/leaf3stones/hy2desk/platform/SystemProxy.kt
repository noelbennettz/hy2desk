package us.leaf3stones.hy2desk.platform

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import us.leaf3stones.hy2desk.AppPaths
import java.io.File
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/**
 * Per-platform system proxy capture / apply / restore.
 *
 * `capture()` returns an opaque string map that `restore()` can feed back later
 * (also after a restart, because it is stored in proxy-state.json). `apply()`
 * merges with the previous values where the platform needs it (Windows bypass
 * list, macOS per-service settings).
 */
object SystemProxy {
    val supported: Boolean get() = impl.supported
    val platform: String get() = impl.name

    fun capture(): Map<String, String>? = impl.capture()
    fun apply(port: Int, previous: Map<String, String>?): Boolean = impl.apply(port, previous)
    fun applyPac(pacUrl: String, previous: Map<String, String>?): Boolean = impl.applyPac(pacUrl, previous)
    fun restore(data: Map<String, String>): Boolean = impl.restore(data)

    private val impl: Impl by lazy {
        when (AppPaths.os) {
            "windows" -> WindowsProxy
            "macos" -> MacProxy
            else -> LinuxProxy
        }
    }

    interface Impl {
        val name: String
        val supported: Boolean
        fun capture(): Map<String, String>?
        fun apply(port: Int, previous: Map<String, String>?): Boolean
        fun applyPac(pacUrl: String, previous: Map<String, String>?): Boolean
        fun restore(data: Map<String, String>): Boolean
    }

    internal data class ExecResult(val code: Int, val output: String)

    private const val MAX_EXEC_OUTPUT_CHARS = 1_000_000

    internal fun exec(vararg command: String, timeoutSeconds: Long = 15): ExecResult {
        val process = try {
            ProcessBuilder(*command).redirectErrorStream(true).start()
        } catch (e: Exception) {
            return ExecResult(-1, e.message ?: e.javaClass.simpleName)
        }
        // Drain stdout on a separate thread so a full pipe cannot deadlock the
        // child and the timeout below actually bounds the whole call.
        val output = StringBuilder()
        val reader = Thread {
            try {
                process.inputStream.bufferedReader().use { stream ->
                    val buffer = CharArray(4096)
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        synchronized(output) {
                            if (output.length < MAX_EXEC_OUTPUT_CHARS) {
                                output.append(buffer, 0, minOf(read, MAX_EXEC_OUTPUT_CHARS - output.length))
                            }
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }.apply {
            isDaemon = true
            name = "hy2desk-exec-reader"
            start()
        }
        val finished = try {
            process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }
        if (!finished) {
            process.destroyForcibly()
            try {
                process.waitFor(2, TimeUnit.SECONDS)
            } catch (_: Exception) {
            }
            try {
                reader.join(500)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
            return ExecResult(-1, synchronized(output) { output.toString() })
        }
        try {
            reader.join(1_000)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        val code = try {
            process.exitValue()
        } catch (_: Exception) {
            -1
        }
        return ExecResult(code, synchronized(output) { output.toString() })
    }

    internal fun onPath(name: String): String? {
        val path = System.getenv("PATH") ?: return null
        return path.split(File.pathSeparator).asSequence()
            .map { File(it, name) }
            .firstOrNull { it.isFile && it.canExecute() }
            ?.absolutePath
    }

    // ---------------------------------------------------------------------
    // Windows: HKCU Internet Settings + InternetSetOption broadcast
    // ---------------------------------------------------------------------
    private object WindowsProxy : Impl {
        override val name = "windows"
        override val supported: Boolean get() = AppPaths.os == "windows"

        private const val KEY = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings"
        private val VALUES = listOf("ProxyEnable", "ProxyServer", "ProxyOverride", "AutoConfigURL")

        private interface WinInet : Library {
            fun InternetSetOptionW(hInternet: Pointer?, dwOption: Int, lpBuffer: Pointer?, dwBufferLength: Int): Boolean
        }

        private fun query(name: String): String? {
            val r = exec("reg", "query", KEY, "/v", name)
            if (r.code != 0) return null
            val regex = Regex("""(?m)^\s*${Regex.escape(name)}\s+(REG_\w+)\s+(.*?)\s*$""")
            val m = regex.find(r.output) ?: return null
            val type = m.groupValues[1]
            val raw = m.groupValues[2]
            return if (type == "REG_DWORD") {
                raw.removePrefix("0x").toLongOrNull(16)?.toString() ?: raw
            } else {
                raw
            }
        }

        private fun set(name: String, value: String?, type: String) {
            if (value == null) {
                exec("reg", "delete", KEY, "/v", name, "/f")
            } else {
                exec("reg", "add", KEY, "/v", name, "/t", type, "/d", value, "/f")
            }
        }

        private fun broadcast() {
            try {
                val wininet = Native.load("wininet", WinInet::class.java)
                wininet.InternetSetOptionW(null, 39, null, 0) // SETTINGS_CHANGED
                wininet.InternetSetOptionW(null, 37, null, 0) // REFRESH
            } catch (e: Throwable) {
                AppPaths.log("wininet broadcast failed: ${e.message}")
            }
        }

        override fun capture(): Map<String, String>? {
            if (!supported) return null
            val map = LinkedHashMap<String, String>()
            for (v in VALUES) query(v)?.let { map[v] = it }
            return map
        }

        override fun apply(port: Int, previous: Map<String, String>?): Boolean {
            if (!supported) return false
            val override = previous?.get("ProxyOverride")?.takeIf { it.isNotBlank() }
                ?: "<local>;localhost;127.*"
            set("ProxyServer", "127.0.0.1:$port", "REG_SZ")
            set("ProxyOverride", override, "REG_SZ")
            set("ProxyEnable", "1", "REG_DWORD")
            broadcast()
            return query("ProxyEnable") == "1" && query("ProxyServer") == "127.0.0.1:$port"
        }

        override fun applyPac(pacUrl: String, previous: Map<String, String>?): Boolean {
            if (!supported) return false
            set("AutoConfigURL", pacUrl, "REG_SZ")
            set("ProxyEnable", "0", "REG_DWORD")
            broadcast()
            return query("AutoConfigURL") == pacUrl && query("ProxyEnable") == "0"
        }

        override fun restore(data: Map<String, String>): Boolean {
            if (!supported) return false
            set("ProxyEnable", data["ProxyEnable"] ?: "0", "REG_DWORD")
            set("ProxyServer", data["ProxyServer"], "REG_SZ")
            set("ProxyOverride", data["ProxyOverride"], "REG_SZ")
            set("AutoConfigURL", data["AutoConfigURL"], "REG_SZ")
            broadcast()
            return true
        }
    }

    // ---------------------------------------------------------------------
    // macOS: networksetup per enabled network service
    // ---------------------------------------------------------------------
    private object MacProxy : Impl {
        override val name = "macos"
        private const val NETWORKSETUP = "/usr/sbin/networksetup"
        override val supported: Boolean get() = AppPaths.os == "macos" && File(NETWORKSETUP).exists()

        private fun services(): List<String> {
            val r = exec(NETWORKSETUP, "-listallnetworkservices")
            if (r.code != 0) return emptyList()
            return r.output.lines().drop(1).map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("*") }
        }

        private fun getProxy(service: String, secure: Boolean): String =
            exec(NETWORKSETUP, if (secure) "-getsecurewebproxy" else "-getwebproxy", service).output

        private fun getAutoProxy(service: String): String =
            exec(NETWORKSETUP, "-getautoproxyurl", service).output

        private data class Parsed(val enabled: Boolean, val server: String, val port: String)

        private data class AutoParsed(val enabled: Boolean, val url: String)

        private fun parseAuto(raw: String): AutoParsed {
            fun field(key: String): String =
                raw.lines().firstOrNull { it.startsWith("$key:") }?.substringAfter(":")?.trim().orEmpty()
            return AutoParsed(
                enabled = field("Enabled").equals("Yes", ignoreCase = true),
                url = field("URL"),
            )
        }

        /** Disabled auto-proxy entries keep only the flag; their stale URL is not restored. */
        private fun summarizeAuto(raw: String): String {
            val p = parseAuto(raw)
            return "Enabled: ${if (p.enabled) "Yes" else "No"}\nURL: ${if (p.enabled) p.url else ""}"
        }

        private fun parse(raw: String): Parsed {
            fun field(key: String): String =
                raw.lines().firstOrNull { it.startsWith("$key:") }?.substringAfter(":")?.trim().orEmpty()
            return Parsed(
                enabled = field("Enabled").equals("Yes", ignoreCase = true),
                server = field("Server"),
                port = field("Port"),
            )
        }

        /** Keep only the fields restore needs; never store proxy usernames/passwords. */
        private fun summarize(raw: String): String {
            val p = parse(raw)
            return "Enabled: ${if (p.enabled) "Yes" else "No"}\nServer: ${p.server}\nPort: ${p.port}"
        }

        override fun capture(): Map<String, String>? {
            if (!supported) return null
            val map = LinkedHashMap<String, String>()
            val svcs = services()
            map["services"] = svcs.joinToString("\n")
            for (s in svcs) {
                map["web|$s"] = summarize(getProxy(s, secure = false))
                map["secure|$s"] = summarize(getProxy(s, secure = true))
                map["auto|$s"] = summarizeAuto(getAutoProxy(s))
            }
            return map
        }

        override fun apply(port: Int, previous: Map<String, String>?): Boolean {
            if (!supported) return false
            val svcs = previous?.get("services")?.lines()?.filter { it.isNotBlank() } ?: services()
            var ok = svcs.isNotEmpty()
            for (s in svcs) {
                ok = exec(NETWORKSETUP, "-setwebproxy", s, "127.0.0.1", port.toString()).code == 0 && ok
                ok = exec(NETWORKSETUP, "-setwebproxystate", s, "on").code == 0 && ok
                ok = exec(NETWORKSETUP, "-setsecurewebproxy", s, "127.0.0.1", port.toString()).code == 0 && ok
                ok = exec(NETWORKSETUP, "-setsecurewebproxystate", s, "on").code == 0 && ok
            }
            return ok
        }

        override fun applyPac(pacUrl: String, previous: Map<String, String>?): Boolean {
            if (!supported) return false
            val svcs = previous?.get("services")?.lines()?.filter { it.isNotBlank() } ?: services()
            var ok = svcs.isNotEmpty()
            for (s in svcs) {
                ok = exec(NETWORKSETUP, "-setautoproxyurl", s, pacUrl).code == 0 && ok
                ok = exec(NETWORKSETUP, "-setautoproxystate", s, "on").code == 0 && ok
                ok = exec(NETWORKSETUP, "-setwebproxystate", s, "off").code == 0 && ok
                ok = exec(NETWORKSETUP, "-setsecurewebproxystate", s, "off").code == 0 && ok
            }
            return ok
        }

        override fun restore(data: Map<String, String>): Boolean {
            if (!supported) return false
            val svcs = data["services"]?.lines()?.filter { it.isNotBlank() } ?: return true
            var ok = true
            for (s in svcs) {
                val autoRaw = data["auto|$s"] ?: continue
                val auto = parseAuto(autoRaw)
                if (auto.enabled && auto.url.isNotBlank()) {
                    ok = exec(NETWORKSETUP, "-setautoproxyurl", s, auto.url).code == 0 && ok
                    ok = exec(NETWORKSETUP, "-setautoproxystate", s, "on").code == 0 && ok
                } else {
                    ok = exec(NETWORKSETUP, "-setautoproxystate", s, "off").code == 0 && ok
                }
            }
            for (s in svcs) {
                for (secure in listOf(false, true)) {
                    val key = (if (secure) "secure|" else "web|") + s
                    val p = parse(data[key] ?: continue)
                    val prefix = if (secure) "-setsecurewebproxy" else "-setwebproxy"
                    val state = if (secure) "-setsecurewebproxystate" else "-setwebproxystate"
                    if (p.enabled) {
                        ok = exec(NETWORKSETUP, prefix, s, p.server, p.port).code == 0 && ok
                        ok = exec(NETWORKSETUP, state, s, "on").code == 0 && ok
                    } else {
                        // -setwebproxy implicitly enables the proxy, so put the
                        // original address/port back first (or clear it when the
                        // service had none) and only then switch the state off.
                        when {
                            p.server.isBlank() -> exec(NETWORKSETUP, prefix, s, "", "")
                            p.server == "0.0.0.0" && p.port == "0" -> exec(NETWORKSETUP, prefix, s, p.server, p.port)
                            else -> exec(NETWORKSETUP, prefix, s, p.server, p.port)
                        }
                        ok = exec(NETWORKSETUP, state, s, "off").code == 0 && ok
                    }
                }
            }
            return ok
        }
    }

    // ---------------------------------------------------------------------
    // Linux: GNOME gsettings or KDE kioslaverc; manual fallback otherwise
    // ---------------------------------------------------------------------
    private object LinuxProxy : Impl {
        override val name = "linux"

        private val desktop = (System.getenv("XDG_CURRENT_DESKTOP").orEmpty() + " " +
            System.getenv("DESKTOP_SESSION").orEmpty()).lowercase()

        private val hasGsettings: Boolean = run {
            val gs = onPath("gsettings") ?: return@run false
            exec(gs, "list-schemas").output.contains("org.gnome.system.proxy")
        }

        private val kdeWrite: String? = listOf("kwriteconfig6", "kwriteconfig5").firstNotNullOfOrNull { onPath(it) }
        private val kdeRead: String? = listOf("kreadconfig6", "kreadconfig5").firstNotNullOfOrNull { onPath(it) }
        private val preferKde = desktop.contains("kde") || desktop.contains("plasma")
        private val useKde = (preferKde || !hasGsettings) && kdeWrite != null && kdeRead != null
        private val useGnome = !useKde && hasGsettings

        override val supported: Boolean get() = useGnome || useKde

        private val gnomeKeys = listOf(
            Triple("org.gnome.system.proxy", "mode", "mode"),
            Triple("org.gnome.system.proxy.http", "host", "http_host"),
            Triple("org.gnome.system.proxy.http", "port", "http_port"),
            Triple("org.gnome.system.proxy.http", "use-authentication", "http_auth"),
            Triple("org.gnome.system.proxy.https", "host", "https_host"),
            Triple("org.gnome.system.proxy.https", "port", "https_port"),
            Triple("org.gnome.system.proxy", "autoconfig-url", "auto_url"),
        )
        private val kdeKeys =
            listOf("ProxyType", "httpProxy", "httpsProxy", "ftpProxy", "socksProxy", "Proxy Config Script")

        override fun capture(): Map<String, String>? {
            val map = LinkedHashMap<String, String>()
            if (useGnome) {
                val gs = onPath("gsettings") ?: return null
                for ((schema, key, id) in gnomeKeys) {
                    val r = exec(gs, "get", schema, key)
                    // Optional keys (e.g. use-authentication) differ between GNOME versions.
                    if (r.code == 0) map["gnome:$id"] = r.output.trim()
                }
                return map
            }
            if (useKde) {
                val kr = kdeRead ?: return null
                for (k in kdeKeys) {
                    val r = exec(kr, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", k)
                    map["kde:$k"] = r.output.trim()
                }
                return map
            }
            return null
        }

        override fun apply(port: Int, previous: Map<String, String>?): Boolean {
            if (useGnome) {
                val gs = onPath("gsettings") ?: return false
                exec(gs, "set", "org.gnome.system.proxy", "mode", "'manual'")
                exec(gs, "set", "org.gnome.system.proxy.http", "host", "'127.0.0.1'")
                exec(gs, "set", "org.gnome.system.proxy.http", "port", port.toString())
                exec(gs, "set", "org.gnome.system.proxy.http", "use-authentication", "false")
                exec(gs, "set", "org.gnome.system.proxy.https", "host", "'127.0.0.1'")
                exec(gs, "set", "org.gnome.system.proxy.https", "port", port.toString())
                return exec(gs, "get", "org.gnome.system.proxy", "mode").output.trim() == "'manual'"
            }
            if (useKde) {
                val kw = kdeWrite ?: return false
                val url = "http://127.0.0.1:$port"
                var ok = exec(
                    kw, "--file", "kioslaverc", "--group", "Proxy Settings",
                    "--key", "ProxyType", "--type", "int", "1",
                ).code == 0
                for (k in listOf("httpProxy", "httpsProxy", "ftpProxy")) {
                    ok = exec(
                        kw, "--file", "kioslaverc", "--group", "Proxy Settings",
                        "--key", k, "--type", "string", url,
                    ).code == 0 && ok
                }
                return ok
            }
            return false
        }

        override fun applyPac(pacUrl: String, previous: Map<String, String>?): Boolean {
            if (useGnome) {
                val gs = onPath("gsettings") ?: return false
                val quoted = "'$pacUrl'"
                val ok = exec(gs, "set", "org.gnome.system.proxy", "autoconfig-url", quoted).code == 0 &&
                    exec(gs, "set", "org.gnome.system.proxy", "mode", "'auto'").code == 0
                return ok &&
                    exec(gs, "get", "org.gnome.system.proxy", "mode").output.trim() == "'auto'" &&
                    exec(gs, "get", "org.gnome.system.proxy", "autoconfig-url").output.trim() == quoted
            }
            if (useKde) {
                val kw = kdeWrite ?: return false
                val kr = kdeRead ?: return false
                var ok = exec(
                    kw, "--file", "kioslaverc", "--group", "Proxy Settings",
                    "--key", "ProxyType", "--type", "int", "2",
                ).code == 0
                ok = exec(
                    kw, "--file", "kioslaverc", "--group", "Proxy Settings",
                    "--key", "Proxy Config Script", "--type", "string", pacUrl,
                ).code == 0 && ok
                return ok &&
                    exec(kr, "--file", "kioslaverc", "--group", "Proxy Settings", "--key", "ProxyType")
                        .output.trim() == "2"
            }
            return false
        }

        override fun restore(data: Map<String, String>): Boolean {
            if (data.keys.any { it.startsWith("gnome:") }) {
                val gs = onPath("gsettings") ?: return false
                var ok = true
                for ((schema, key, id) in gnomeKeys) {
                    val raw = data["gnome:$id"] ?: continue
                    ok = exec(gs, "set", schema, key, raw).code == 0 && ok
                }
                return ok
            }
            if (data.keys.any { it.startsWith("kde:") }) {
                val kw = kdeWrite ?: return false
                var ok = true
                for (k in kdeKeys) {
                    val raw = data["kde:$k"] ?: continue
                    val type = if (k == "ProxyType") "int" else "string"
                    val value = if (raw.isEmpty() && type == "int") "0" else raw
                    ok = exec(
                        kw, "--file", "kioslaverc", "--group", "Proxy Settings",
                        "--key", k, "--type", type, value,
                    ).code == 0 && ok
                }
                return ok
            }
            return true
        }
    }
}

/** Captures / applies / restores while persisting the pre-change snapshot. */
class SystemProxyManager(
    private val stateFile: Path = AppPaths.proxyStateFile,
) {
    private val store = us.leaf3stones.hy2desk.data.ProxyStateStore(stateFile)

    var applied: Boolean = false
        private set

    /** True when a snapshot is still on disk because restoring it failed. */
    var pendingReset: Boolean = false
        private set

    /** Restore anything a previous run left behind (crash, power loss, kill). */
    fun repairStale(): Boolean {
        val snap = store.load() ?: run {
            pendingReset = false
            return false
        }
        val restored = try {
            SystemProxy.restore(snap.data)
        } catch (e: Exception) {
            AppPaths.log("stale system proxy restore failed: ${e.message}")
            false
        }
        AppPaths.log("repaired stale system proxy snapshot: restored=$restored")
        if (restored) {
            store.clear()
            pendingReset = false
        } else {
            // Keep the snapshot so the reset button can retry with the exact
            // values captured before Hy2desk changed anything.
            AppPaths.log("kept proxy-state.json for manual reset")
            pendingReset = true
        }
        applied = false
        return restored
    }

    /**
     * Returns null on success (or when unsupported), or a failure description.
     * Unsupported desktops are reported via [SystemProxy.supported] before call.
     */
    fun apply(port: Int): String? = applySnapshot("system proxy apply failed") { previous ->
        SystemProxy.apply(port, previous)
    }

    /** Point the desktop at a PAC auto-config URL instead of a manual proxy. */
    fun applyPac(pacUrl: String): String? = applySnapshot("system proxy PAC apply failed") { previous ->
        SystemProxy.applyPac(pacUrl, previous)
    }

    private fun applySnapshot(label: String, change: (Map<String, String>) -> Boolean): String? {
        if (!SystemProxy.supported) return "unsupported"
        val previous = SystemProxy.capture()
        if (previous == null) {
            AppPaths.log("system proxy capture failed")
            return "capture failed"
        }
        store.save(
            us.leaf3stones.hy2desk.data.ProxySnapshot(
                platform = SystemProxy.platform,
                data = previous,
            ),
        )
        val ok = try {
            change(previous)
        } catch (e: Exception) {
            AppPaths.log("$label: ${e.message}")
            false
        }
        if (!ok) {
            val rolledBack = try {
                SystemProxy.restore(previous)
            } catch (_: Exception) {
                false
            }
            if (rolledBack) {
                store.clear()
                pendingReset = false
            } else {
                pendingReset = true
            }
            applied = false
            return "apply failed"
        }
        applied = true
        pendingReset = false
        return null
    }

    fun restore(): Boolean {
        val snap = store.load()
        if (applied || snap != null) {
            val ok = snap?.let {
                try {
                    SystemProxy.restore(it.data)
                } catch (e: Exception) {
                    AppPaths.log("system proxy restore failed: ${e.message}")
                    false
                }
            } ?: true
            if (ok) {
                store.clear()
                applied = false
                pendingReset = false
            } else {
                // Keep the snapshot on disk: the user can retry from Settings.
                pendingReset = true
            }
            return ok
        }
        applied = false
        pendingReset = false
        return true
    }
}
