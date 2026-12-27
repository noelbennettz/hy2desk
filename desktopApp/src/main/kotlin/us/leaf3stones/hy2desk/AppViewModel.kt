package us.leaf3stones.hy2desk

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import us.leaf3stones.hy2desk.core.CoreProcess
import us.leaf3stones.hy2desk.core.LatencyProbe
import us.leaf3stones.hy2desk.core.TrafficStats
import us.leaf3stones.hy2desk.core.TunnelState
import us.leaf3stones.hy2desk.core.reserveLoopbackPorts
import us.leaf3stones.hy2desk.data.AppJson
import us.leaf3stones.hy2desk.data.CoreDiagnosis
import us.leaf3stones.hy2desk.data.CoreProblem
import us.leaf3stones.hy2desk.data.HysteriaConfigBuilder
import us.leaf3stones.hy2desk.data.HysteriaUri
import us.leaf3stones.hy2desk.data.Profile
import us.leaf3stones.hy2desk.data.ProfileMerge
import us.leaf3stones.hy2desk.data.ProfileStore
import us.leaf3stones.hy2desk.data.Redact
import us.leaf3stones.hy2desk.data.Settings
import us.leaf3stones.hy2desk.data.SettingsStore
import us.leaf3stones.hy2desk.data.WindowBounds
import us.leaf3stones.hy2desk.i18n.Strings
import us.leaf3stones.hy2desk.i18n.Translator
import us.leaf3stones.hy2desk.platform.Autostart
import us.leaf3stones.hy2desk.platform.DeepLink
import us.leaf3stones.hy2desk.platform.SingleInstance
import us.leaf3stones.hy2desk.platform.SystemProxy
import us.leaf3stones.hy2desk.platform.SystemProxyManager
import us.leaf3stones.hy2desk.proxy.LocalProxy
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

private const val MAX_CORE_LOG_BYTES = 1_000_000L

/** Start a normal launch connected to the remembered profile (not with a link). */
internal fun shouldAutoConnectOnLaunch(initialLink: String?, settings: Settings, selectedId: String?): Boolean =
    initialLink == null && settings.autoConnectOnLaunch && selectedId != null

data class Ports(val http: Int = 8080, val socks: Int = 1080)

data class UiNotification(val title: String, val message: String, val error: Boolean = true)

object AppInfo {
    const val VERSION = "0.1.0"
    const val SOURCE_URL = "https://github.com/noelbennettz/hy2desk"
    const val RELEASES_URL = "https://github.com/noelbennettz/hy2desk/releases"
}

class AppViewModel(
    initialLink: String? = null,
    val traySupported: Boolean = true,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val profileStore = ProfileStore()
    private val settingsStore = SettingsStore()
    private val proxyManager = SystemProxyManager()
    private val core = CoreProcess(AppPaths.coreBinary())
    private val relay = LocalProxy()
    private val latencyProbe by lazy { LatencyProbe(AppPaths.coreBinary()) }

    private val _profiles = MutableStateFlow<List<Profile>>(emptyList())
    val profiles: StateFlow<List<Profile>> = _profiles.asStateFlow()

    private val _settings = MutableStateFlow(Settings())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _selectedId = MutableStateFlow<String?>(null)
    val selectedId: StateFlow<String?> = _selectedId.asStateFlow()

    private val _tunnelState = MutableStateFlow<TunnelState>(TunnelState.Idle)
    val tunnelState: StateFlow<TunnelState> = _tunnelState.asStateFlow()

    private val _activeProfileId = MutableStateFlow<String?>(null)
    val activeProfileId: StateFlow<String?> = _activeProfileId.asStateFlow()

    private val _problem = MutableStateFlow<CoreProblem?>(null)
    val problem: StateFlow<CoreProblem?> = _problem.asStateFlow()

    private val _proxyApplied = MutableStateFlow(false)
    val proxyApplied: StateFlow<Boolean> = _proxyApplied.asStateFlow()

    private val _systemProxyNotice = MutableStateFlow<String?>(null)
    val systemProxyNotice: StateFlow<String?> = _systemProxyNotice.asStateFlow()

    private val _proxyResetNeeded = MutableStateFlow(false)
    val proxyResetNeeded: StateFlow<Boolean> = _proxyResetNeeded.asStateFlow()

    private val _latency = MutableStateFlow<Map<String, Int?>>(emptyMap())
    val latency: StateFlow<Map<String, Int?>> = _latency.asStateFlow()

    private val _latencyTesting = MutableStateFlow<Set<String>>(emptySet())
    val latencyTesting: StateFlow<Set<String>> = _latencyTesting.asStateFlow()

    private val _stats = MutableStateFlow(TrafficStats())
    val stats: StateFlow<TrafficStats> = _stats.asStateFlow()

    private val _coreLog = MutableStateFlow<List<String>>(emptyList())
    val coreLog: StateFlow<List<String>> = _coreLog.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _incomingLink = MutableStateFlow<String?>(null)
    val incomingLink: StateFlow<String?> = _incomingLink.asStateFlow()

    private val _ports = MutableStateFlow(Ports())
    val ports: StateFlow<Ports> = _ports.asStateFlow()

    private val _notifications = MutableSharedFlow<UiNotification>(extraBufferCapacity = 8)
    val notifications = _notifications.asSharedFlow()

    private val _openSettingsRequests = MutableStateFlow(0)
    val openSettingsRequests: StateFlow<Int> = _openSettingsRequests.asStateFlow()

    private val _showWindowRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val showWindowRequests = _showWindowRequests.asSharedFlow()

    fun requestOpenSettings() {
        _openSettingsRequests.update { it + 1 }
    }

    private var tickerJob: Job? = null
    private var pendingJob: Job? = null
    private val sessionMutex = Mutex()

    @Volatile
    private var sessionGen = 0

    @Volatile
    private var sessionConfig: Path? = null

    @Volatile
    private var coreLogFile: Path? = null

    val peerSupported: Boolean get() = SystemProxy.supported

    init {
        val loadedSettings = settingsStore.load()
        _settings.value = loadedSettings
        val loadedProfiles = profileStore.load()
        _profiles.value = loadedProfiles
        _selectedId.value = loadedProfiles.firstOrNull { it.id == loadedSettings.selectedProfileId }?.id
            ?: loadedProfiles.firstOrNull()?.id

        // Restore anything a crashed or force-quit previous run left behind.
        val repaired = proxyManager.repairStale()
        if (repaired) AppPaths.log("restored stale system proxy on startup")
        _proxyResetNeeded.value = proxyManager.pendingReset
        CoreProcess.killOrphanCores()
        cleanStaleSessionFiles()

        if (loadedSettings.autostart && Autostart.supported && !Autostart.isEnabled()) {
            Autostart.set(true)
        }
        DeepLink.register()

        pendingJob = scope.launch {
            while (isActive) {
                for (item in SingleInstance.takePendingLinks()) {
                    if (item == SingleInstance.SHOW_SENTINEL) {
                        _showWindowRequests.tryEmit(Unit)
                    } else {
                        _incomingLink.value = item
                    }
                }
                delay(600)
            }
        }

        if (initialLink != null) _incomingLink.value = initialLink
        if (loadedSettings.autoTestLatency) scope.launch { autoTestPending() }
        // A cold start with a share link opens the import dialog instead of
        // silently bringing up the previous session.
        if (shouldAutoConnectOnLaunch(initialLink, loadedSettings, _selectedId.value)) {
            connect(_selectedId.value)
        }

        // Logout or shutdown should still restore the proxy and stop the core.
        Runtime.getRuntime().addShutdownHook(Thread({ shutdown() }, "hy2desk-shutdown"))
    }

    // ---- helpers -------------------------------------------------------

    private fun translator(): Translator = Translator(Strings.resolve(_settings.value.language))

    private fun toast(text: String) {
        _message.value = text
    }

    fun clearMessage() {
        _message.value = null
    }

    fun consumeIncomingLink() {
        _incomingLink.value = null
    }

    /** A link delivered by the OS while the app is running (macOS Apple Event). */
    fun acceptExternalLink(link: String) {
        val extracted = HysteriaUri.extractLink(link) ?: return
        _incomingLink.value = extracted
    }

    private fun persistSettings(new: Settings) {
        _settings.value = new
        settingsStore.save(new)
    }

    private fun persistProfiles(list: List<Profile>) {
        _profiles.value = list
        profileStore.save(list)
    }

    private fun copyToClipboard(text: String) {
        try {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        } catch (e: Exception) {
            AppPaths.log("clipboard copy failed: ${e.message}")
        }
    }

    // ---- profiles ------------------------------------------------------

    fun selectProfile(id: String) {
        if (_profiles.value.none { it.id == id }) return
        val changed = _selectedId.value != id
        _selectedId.value = id
        persistSettings(_settings.value.copy(selectedProfileId = id))
        if (changed && _tunnelState.value is TunnelState.Error) {
            _tunnelState.value = TunnelState.Idle
        }
    }

    /** A profile click: select when idle, or move the live connection to it. */
    fun chooseProfile(id: String) {
        if (_profiles.value.none { it.id == id }) return
        when (val st = _tunnelState.value) {
            is TunnelState.Connected -> {
                if (_activeProfileId.value == id) selectProfile(id) else switchProfile(id)
            }
            is TunnelState.Connecting, is TunnelState.Disconnecting -> {
                if (_selectedId.value == id) selectProfile(id) else switchProfile(id)
            }
            else -> selectProfile(id)
        }
    }

    /** Rebuild the session for [id], tearing down the current one if needed. */
    fun switchProfile(id: String) {
        val profile = _profiles.value.firstOrNull { it.id == id } ?: return
        val st = _tunnelState.value
        val idle = st !is TunnelState.Connected &&
            st !is TunnelState.Connecting &&
            st !is TunnelState.Disconnecting
        if (idle) {
            selectProfile(id)
            return
        }
        _selectedId.value = id
        persistSettings(_settings.value.copy(selectedProfileId = id))
        val gen = ++sessionGen
        _tunnelState.value = TunnelState.Connecting
        _problem.value = null
        _systemProxyNotice.value = null
        _proxyApplied.value = false
        scope.launch {
            sessionMutex.withLock {
                if (gen != sessionGen) return@withLock
                teardownLocked(restoreProxy = true)
                if (gen != sessionGen) return@withLock
                doConnect(profile, gen)
            }
        }
    }

    fun importLink(text: String): Boolean {
        val link = HysteriaUri.extractLink(text) ?: return false
        val incoming = HysteriaUri.parse(link) ?: return false
        val existing = _profiles.value
        val resolved = ProfileMerge.resolve(existing, incoming)
        val list = if (existing.any { it.id == resolved.id }) {
            existing.map { if (it.id == resolved.id) resolved else it }
        } else {
            existing + resolved
        }
        persistProfiles(list)
        _selectedId.value = resolved.id
        persistSettings(_settings.value.copy(selectedProfileId = resolved.id))
        toast(translator().t("import_success"))
        return true
    }

    fun saveProfile(profile: Profile) {
        val existing = _profiles.value
        val list = if (existing.any { it.id == profile.id }) {
            existing.map { if (it.id == profile.id) profile else it }
        } else {
            existing + profile
        }
        persistProfiles(list)
        _selectedId.value = profile.id
        persistSettings(_settings.value.copy(selectedProfileId = profile.id))
        toast(translator().t("saved"))
    }

    fun deleteProfile(id: String) {
        val profile = _profiles.value.firstOrNull { it.id == id } ?: return
        if (isProfileInUse(id)) {
            toast(translator().t("delete_profile_in_use_message", profile.name))
            return
        }
        val list = _profiles.value.filterNot { it.id == id }
        persistProfiles(list)
        _latency.update { it - id }
        if (_selectedId.value == id) {
            val next = list.firstOrNull()?.id
            _selectedId.value = next
            persistSettings(_settings.value.copy(selectedProfileId = next))
        }
    }

    fun isProfileInUse(id: String): Boolean {
        val st = _tunnelState.value
        return _activeProfileId.value == id &&
            (st is TunnelState.Connected || st is TunnelState.Connecting || st is TunnelState.Disconnecting)
    }

    fun shareProfile(profile: Profile) {
        copyToClipboard(HysteriaUri.build(profile))
        toast(translator().t("link_copied"))
    }

    fun copyText(text: String) {
        copyToClipboard(text)
        toast(translator().t("copied"))
    }

    // ---- settings ------------------------------------------------------

    fun setShowAddress(enabled: Boolean) = persistSettings(_settings.value.copy(showAddress = enabled))

    fun setLiveTraffic(enabled: Boolean) {
        persistSettings(_settings.value.copy(liveTraffic = enabled))
        if (!enabled) {
            tickerJob?.cancel()
            tickerJob = null
        } else if (_tunnelState.value is TunnelState.Connected) {
            startTicker()
        }
    }
    fun setCloseToTray(enabled: Boolean) = persistSettings(_settings.value.copy(closeToTray = enabled))
    fun setTheme(theme: String) = persistSettings(_settings.value.copy(theme = theme))
    fun setLanguage(language: String) = persistSettings(_settings.value.copy(language = language))
    fun saveWindowBounds(bounds: WindowBounds?) = persistSettings(_settings.value.copy(window = bounds))

    fun setAutoTestLatency(enabled: Boolean) {
        persistSettings(_settings.value.copy(autoTestLatency = enabled))
        if (enabled) scope.launch { autoTestPending() }
    }

    fun setAutostart(enabled: Boolean) {
        if (!Autostart.supported || !Autostart.set(enabled)) {
            toast(translator().t("autostart_failed"))
            return
        }
        persistSettings(_settings.value.copy(autostart = enabled))
    }

    fun setAutoConnectOnLaunch(enabled: Boolean) =
        persistSettings(_settings.value.copy(autoConnectOnLaunch = enabled))

    fun setAutoSystemProxy(enabled: Boolean) {
        persistSettings(_settings.value.copy(autoSystemProxy = enabled))
        if (!enabled) {
            scope.launch {
                if (proxyManager.applied) proxyManager.restore()
                _proxyApplied.value = false
                _proxyResetNeeded.value = proxyManager.pendingReset
                _systemProxyNotice.value = null
            }
        } else if (_tunnelState.value is TunnelState.Connected) {
            scope.launch { applySystemProxyForCurrentSession() }
        }
    }

    /** Retry restoring the snapshot left on disk after an earlier failed restore. */
    fun resetSystemProxy() {
        scope.launch {
            val t = translator()
            val ok = proxyManager.restore()
            _proxyApplied.value = proxyManager.applied
            _proxyResetNeeded.value = proxyManager.pendingReset
            toast(t.t(if (ok) "reset_system_proxy_done" else "reset_system_proxy_failed"))
        }
    }

    // ---- latency -------------------------------------------------------

    fun testLatency(profileId: String) {
        val profile = _profiles.value.firstOrNull { it.id == profileId } ?: return
        if (profileId in _latencyTesting.value) return
        scope.launch { measureLatency(profile) }
    }

    private suspend fun measureLatency(profile: Profile): Int? {
        _latencyTesting.update { it + profile.id }
        val ms = try {
            if (AppPaths.coreResourceAvailable()) latencyProbe.measure(profile) else null
        } catch (e: Exception) {
            AppPaths.log("latency test threw: ${e.message}")
            null
        }
        _latency.update { it + (profile.id to ms) }
        _latencyTesting.update { it - profile.id }
        return ms
    }

    private suspend fun autoTestPending() {
        val pending = _profiles.value.filter { it.id !in _latency.value && it.id !in _latencyTesting.value }
        for (p in pending) {
            if (!scope.isActive) return
            measureLatency(p)
        }
    }

    // ---- connect / disconnect -----------------------------------------

    fun toggleConnection() {
        when (_tunnelState.value) {
            is TunnelState.Connected, is TunnelState.Connecting, is TunnelState.Disconnecting -> disconnect()
            else -> connect()
        }
    }

    fun connect(profileId: String? = null) {
        val st = _tunnelState.value
        if (st is TunnelState.Connected || st is TunnelState.Connecting || st is TunnelState.Disconnecting) return
        val id = profileId ?: _selectedId.value ?: _profiles.value.firstOrNull()?.id
        val profile = _profiles.value.firstOrNull { it.id == id } ?: return
        _selectedId.value = profile.id
        persistSettings(_settings.value.copy(selectedProfileId = profile.id))
        val gen = ++sessionGen
        _tunnelState.value = TunnelState.Connecting
        _problem.value = null
        _systemProxyNotice.value = null
        _proxyApplied.value = false
        scope.launch {
            sessionMutex.withLock {
                if (gen != sessionGen) return@withLock
                doConnect(profile, gen)
            }
        }
    }

    /** Runs with [sessionMutex] held and only while [gen] is still current. */
    private suspend fun doConnect(profile: Profile, initialGen: Int) {
        val t = translator()
        var gen = initialGen
        if (gen != sessionGen) return
        if (!AppPaths.coreResourceAvailable()) {
            fail(t.t("error_core_missing"), gen)
            return
        }
        val logFile = AppPaths.logsDir.resolve(
            "core-" + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".log",
        )
        coreLogFile = logFile
        _coreLog.value = emptyList()
        try {
            Files.writeString(logFile, "")
            AppPaths.restrictFile(logFile)
        } catch (_: Exception) {
        }
        var attempt = 0
        while (true) {
            attempt++
            if (gen != sessionGen) return
            val reserved = reserveLoopbackPorts() ?: run {
                fail(t.t("error_proxy_ports"), gen)
                return
            }
            val internalSocks = reserved.socksPort
            val internalHttp = reserved.httpPort
            val configFile = AppPaths.sessionDir.resolve("session.yaml")
            try {
                cleanStaleSessionFiles()
                val yaml = HysteriaConfigBuilder.build(
                    profile = profile,
                    proxyAuth = null,
                    socksPort = internalSocks,
                    httpPort = internalHttp,
                    lazy = true,
                )
                Files.writeString(configFile, yaml)
                AppPaths.restrictFile(configFile)
                sessionConfig = configFile
            } catch (e: Exception) {
                reserved.close()
                AppPaths.log("could not write session config: ${e.message}")
                fail(t.t("error_core_start"), gen)
                return
            }
            if (gen != sessionGen) {
                reserved.close()
                deleteSessionConfig()
                return
            }
            // Release the reserved ports only right before the core starts.
            reserved.close()
            val attemptGen = gen
            val started = core.start(
                configFile = configFile,
                onLine = { line -> onCoreLine(line, logFile, attemptGen) },
                onExit = { onCoreExit(attemptGen) },
            )
            if (!started) {
                fail(t.t("error_core_start"), attemptGen)
                return
            }

            val listening = CoreProcess.awaitListening(
                ports = listOf(internalHttp, internalSocks),
                timeoutMs = 10_000,
                alive = { attemptGen == sessionGen && core.isAlive },
            )
            if (attemptGen != sessionGen) {
                core.stop()
                deleteSessionConfig()
                return
            }
            if (!listening) {
                core.stop()
                deleteSessionConfig()
                if (attempt < 2) {
                    AppPaths.log("core listeners unavailable on attempt $attempt, retrying with new ports")
                    gen = ++sessionGen
                    _coreLog.value = emptyList()
                    continue
                }
                fail(t.t("error_core_listen"), attemptGen)
                return
            }

            val relayOk = relay.start(
                preferredHttp = 8080,
                preferredSocks = 1080,
                coreHttpPort = internalHttp,
                coreSocksPort = internalSocks,
            )
            if (!relayOk) {
                core.stop()
                deleteSessionConfig()
                fail(t.t("error_proxy_ports"), attemptGen)
                return
            }
            if (attemptGen != sessionGen) {
                // A disconnect raced the relay startup: clean up what was just started.
                relay.stop()
                core.stop()
                deleteSessionConfig()
                return
            }
            _ports.value = Ports(http = relay.httpPort, socks = relay.socksPort)
            _stats.value = TrafficStats()
            _activeProfileId.value = profile.id
            _proxyApplied.value = false
            _tunnelState.value = TunnelState.Connected
            if (_settings.value.liveTraffic) startTicker()
            if (_settings.value.autoSystemProxy) applySystemProxyForCurrentSession()
            return
        }
    }

    private fun onCoreLine(line: String, logFile: Path, gen: Int) {
        val redacted = Redact.logLine(line)
        try {
            if (!Files.exists(logFile) || Files.size(logFile) < MAX_CORE_LOG_BYTES) {
                Files.writeString(
                    logFile,
                    redacted + "\n",
                    StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND,
                )
                AppPaths.restrictFile(logFile)
            }
        } catch (_: Exception) {
        }
        _coreLog.update { (it + redacted).takeLast(400) }
        if (gen != sessionGen) return
        if (CoreDiagnosis.connectionEstablished(redacted)) {
            _problem.value = null
        } else {
            CoreDiagnosis.classify(redacted)?.let { p ->
                if (_tunnelState.value is TunnelState.Connected) _problem.value = p
            }
        }
    }

    private fun onCoreExit(gen: Int) {
        if (gen != sessionGen) return // intentional stop: teardown handles it
        scope.launch { handleUnexpectedExit(gen) }
    }

    private suspend fun handleUnexpectedExit(gen: Int) {
        sessionMutex.withLock {
            if (gen != sessionGen) return@withLock
            sessionGen++
            AppPaths.log("core exited unexpectedly")
            val t = translator()
            teardownLocked(restoreProxy = true)
            _tunnelState.value = TunnelState.Error(t.t("error_core_exited"))
            _notifications.tryEmit(
                UiNotification(t.t("notification_core_exited_title"), t.t("notification_core_exited_message")),
            )
        }
    }

    private fun applySystemProxyForCurrentSession() {
        if (_tunnelState.value !is TunnelState.Connected) return
        if (!_settings.value.autoSystemProxy) return
        val t = translator()
        val address = "127.0.0.1:${_ports.value.http}"
        if (!SystemProxy.supported) {
            _systemProxyNotice.value = t.t("proxy_auto_unavailable")
            _proxyApplied.value = false
            _proxyResetNeeded.value = proxyManager.pendingReset
            return
        }
        val error = proxyManager.apply(_ports.value.http)
        _proxyResetNeeded.value = proxyManager.pendingReset
        if (error == null) {
            _proxyApplied.value = true
            _systemProxyNotice.value = null
            AppPaths.log("system proxy applied on $address")
        } else {
            _proxyApplied.value = false
            _systemProxyNotice.value = t.t("proxy_apply_failed", address)
            AppPaths.log("system proxy apply failed: $error")
        }
    }

    fun disconnect() {
        val st = _tunnelState.value
        if (st is TunnelState.Idle || st is TunnelState.Disconnecting) return
        val gen = ++sessionGen
        _tunnelState.value = TunnelState.Disconnecting
        scope.launch {
            sessionMutex.withLock {
                if (gen != sessionGen) return@withLock
                teardownLocked(restoreProxy = true)
                _tunnelState.value = TunnelState.Idle
            }
        }
    }

    /** Runs with [sessionMutex] held. */
    private fun fail(message: String, gen: Int) {
        if (gen != sessionGen) return
        sessionGen++
        teardownLocked(restoreProxy = true)
        _tunnelState.value = TunnelState.Error(message)
        val t = translator()
        _notifications.tryEmit(
            UiNotification(t.t("notification_core_exited_title"), message),
        )
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            var lastTx = 0L
            var lastRx = 0L
            var lastTime = System.nanoTime()
            while (isActive) {
                delay(1_000)
                val (tx, rx) = relay.totals()
                val now = System.nanoTime()
                val dt = (now - lastTime) / 1_000_000_000.0
                _stats.value = TrafficStats(
                    txRate = if (dt > 0) ((tx - lastTx) / dt).toLong().coerceAtLeast(0) else 0,
                    rxRate = if (dt > 0) ((rx - lastRx) / dt).toLong().coerceAtLeast(0) else 0,
                    txTotal = tx,
                    rxTotal = rx,
                )
                lastTx = tx
                lastRx = rx
                lastTime = now
            }
        }
    }

    /** Stop everything and (optionally) restore the system proxy. Idempotent. */
    private fun teardownLocked(restoreProxy: Boolean) {
        tickerJob?.cancel()
        tickerJob = null
        if (restoreProxy) {
            try {
                if (proxyManager.applied) proxyManager.restore()
            } catch (e: Exception) {
                AppPaths.log("system proxy restore failed: ${e.message}")
            }
        }
        _proxyApplied.value = false
        _proxyResetNeeded.value = proxyManager.pendingReset
        try {
            relay.stop()
        } catch (_: Exception) {
        }
        try {
            core.stop()
        } catch (_: Exception) {
        }
        deleteSessionConfig()
        _ports.value = Ports()
        _activeProfileId.value = null
        _problem.value = null
        _systemProxyNotice.value = null
    }

    private fun deleteSessionConfig() {
        sessionConfig?.let { file -> quiet { Files.deleteIfExists(file) } }
        sessionConfig = null
    }

    private fun cleanStaleSessionFiles() {
        try {
            Files.newDirectoryStream(AppPaths.sessionDir, "*.yaml").use { stream ->
                stream.forEach { file -> quiet { Files.deleteIfExists(file) } }
            }
        } catch (_: Exception) {
        }
    }

    // ---- diagnostics ---------------------------------------------------

    fun exportLogs() {
        scope.launch {
            val t = translator()
            try {
                Files.createDirectories(AppPaths.exportsDir)
                AppPaths.restrictDir(AppPaths.exportsDir)
                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                val zip = AppPaths.exportsDir.resolve("hy2desk-logs-$stamp.zip")
                ZipOutputStream(Files.newOutputStream(zip)).use { zos ->
                    fun add(name: String, bytes: ByteArray) {
                        zos.putNextEntry(ZipEntry(name))
                        zos.write(bytes)
                        zos.closeEntry()
                    }
                    if (Files.exists(AppPaths.appLogFile)) {
                        add("app.log", Files.readAllBytes(AppPaths.appLogFile))
                    }
                    var count = 0
                    try {
                        Files.newDirectoryStream(AppPaths.logsDir, "core-*.log").use { stream ->
                            stream.sortedByDescending { it.fileName.toString() }.forEach { p ->
                                if (count < 5) {
                                    add(p.fileName.toString(), Files.readAllBytes(p))
                                    count++
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                    sessionConfig?.let { p ->
                        if (Files.exists(p)) add("session.yaml", Redact.config(Files.readString(p)).toByteArray())
                    }
                    val env = buildString {
                        appendLine("hy2desk ${AppInfo.VERSION}")
                        appendLine("os=${AppPaths.os} platform=${AppPaths.corePlatform}")
                        appendLine("java=${System.getProperty("java.version")}")
                        appendLine("systemProxySupported=${SystemProxy.supported} platform=${SystemProxy.platform}")
                        appendLine("traySupported=$traySupported")
                        appendLine("settings=" + AppJson.json.encodeToString(Settings.serializer(), _settings.value))
                    }
                    add("environment.txt", env.toByteArray())
                }
                AppPaths.restrictFile(zip)
                AppPaths.log("logs exported to $zip")
                toast(t.t("export_success") + ": " + zip)
            } catch (e: Exception) {
                AppPaths.log("log export failed: ${e.message}")
                toast(t.t("export_failed"))
            }
        }
    }

    /** Called when the window/app is exiting. Blocking, best-effort. */
    fun shutdown() {
        sessionGen++
        pendingJob?.cancel()
        try {
            teardownLocked(restoreProxy = true)
        } catch (_: Exception) {
        }
        try {
            scope.cancel()
        } catch (_: Exception) {
        }
    }
}
