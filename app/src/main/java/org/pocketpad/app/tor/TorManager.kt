package org.pocketpad.app.tor

import android.app.Application
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.briarproject.android.dontkillmelib.wakelock.AndroidWakeLockManagerFactory
import org.briarproject.onionwrapper.AndroidTorWrapper
import org.briarproject.onionwrapper.CircumventionProvider
import org.briarproject.onionwrapper.CircumventionProviderFactory
import org.briarproject.onionwrapper.TorWrapper
import org.pocketpad.app.settings.AppSettings

/**
 * Starts and stops the Tor client (Briar's onionwrapper) and reports its state.
 *
 * Tor runs as a separate process started from the native library folder. Tor keeps its own state in
 * the app's no-backup folder, so a panic wipe removes it too. All start and stop work runs on one
 * background thread because the wrapper must not start and stop at the same time.
 *
 * Bridges: the wrapper ships bridge lists per country, and the user can save bridges of their own.
 * Depending on the user's choice Tor connects directly, through Snowflake, through the user's bridges
 * or through the built-in obfs4 bridges. In automatic mode a monitor moves on to the next way
 * when the connection does not finish in time (see [BridgePlanner]).
 */
class TorManager private constructor(context: Context) {

    private val app = context.applicationContext as Application
    private val settings = AppSettings(app)
    private val ioExecutor = Executors.newCachedThreadPool()
    private val control = Executors.newSingleThreadExecutor()
    private val scheduler = Executors.newSingleThreadScheduledExecutor()
    private val eventExecutor: Executor = ContextCompat.getMainExecutor(app)
    private val wakeLockManager = AndroidWakeLockManagerFactory.createAndroidWakeLockManager(app)
    private val circumvention = CircumventionProviderFactory.createCircumventionProvider()
    private val customBridges = CustomBridgeStore(app)

    private val _state = MutableStateFlow(TorUi())
    val state: StateFlow<TorUi> = _state.asStateFlow()

    @Volatile
    private var wrapper: TorWrapper? = null

    private var stage = BridgeStage.DIRECT
    private var stageSinceMs = 0L
    private var monitor: ScheduledFuture<*>? = null

    private val _uploaded = MutableStateFlow<Set<String>>(emptySet())

    /** Onion addresses (without ".onion") whose descriptor Tor has published during this connection. */
    val uploaded: StateFlow<Set<String>> = _uploaded.asStateFlow()

    /** The running Tor wrapper, or null when Tor is not running. Used to publish the onion service. */
    fun wrapperOrNull(): TorWrapper? = wrapper

    /** Called on the main thread by the wrapper. */
    private val observer = object : TorWrapper.Observer {
        override fun onState(s: TorWrapper.TorState) {
            _state.update { current ->
                when (s) {
                    TorWrapper.TorState.NOT_STARTED, TorWrapper.TorState.STOPPED ->
                        current.copy(phase = TorPhase.OFF, percent = 0)
                    TorWrapper.TorState.STARTING, TorWrapper.TorState.STARTED, TorWrapper.TorState.DISABLED ->
                        current.copy(phase = TorPhase.STARTING)
                    TorWrapper.TorState.CONNECTING -> current.copy(phase = TorPhase.CONNECTING)
                    TorWrapper.TorState.CONNECTED -> current.copy(phase = TorPhase.CONNECTED, percent = 100)
                    TorWrapper.TorState.STOPPING -> current.copy(phase = TorPhase.STOPPING)
                }
            }
        }

        override fun onBootstrapPercentage(percentage: Int) {
            _state.update { it.copy(percent = percentage.coerceIn(0, 100)) }
        }

        override fun onHsDescriptorUpload(onion: String) {
            _uploaded.update { it + onion }
        }

        override fun onClockSkewDetected(skewSeconds: Long) {
            _state.update { it.copy(clockSkewSeconds = skewSeconds) }
        }
    }

    /** Starts Tor and connects to the Tor network. Does nothing if it is already running. */
    fun connect() {
        control.execute { doConnect() }
    }

    /** Disconnects from the Tor network and stops the Tor process. */
    fun disconnect() {
        control.execute { doDisconnect() }
    }

    /** Stops Tor and starts it again (used when the connection method changes). */
    fun reconnect() {
        control.execute {
            doDisconnect()
            doConnect()
        }
    }

    /** Stops Tor and waits (up to [timeoutMs]) until it is gone. Used before deleting Tor's files. */
    fun stopAndWait(timeoutMs: Long) {
        try {
            control.submit { doDisconnect() }.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            // Give up waiting; the files are deleted anyway and the process ends with the app.
        }
    }

    private fun doConnect() {
        val phase = _state.value.phase
        if (wrapper != null || phase == TorPhase.STARTING || phase == TorPhase.CONNECTING || phase == TorPhase.CONNECTED) return
        val mode = settings.bridgeMode
        val region = settings.bridgeRegion
        stage = BridgePlanner.initialStage(mode)
        stageSinceMs = SystemClock.elapsedRealtime()
        _state.value = TorUi(phase = TorPhase.STARTING, stage = stage)
        val tor = AndroidTorWrapper(
            app,
            wakeLockManager,
            ioExecutor,
            eventExecutor,
            architectureName(),
            File(app.noBackupFilesDir, "tor"),
            SOCKS_PORT,
            CONTROL_PORT,
        )
        tor.setObserver(observer)
        wrapper = tor
        try {
            tor.start()
            // Bridges must be set before the network is enabled, so Tor never tries the wrong way first.
            applyStage(tor, stage, region)
            tor.enableNetwork(true)
            startMonitor(mode, region)
        } catch (e: Exception) {
            try {
                tor.stop()
            } catch (ignored: Exception) {
                // Already stopped or never started.
            }
            wrapper = null
            _uploaded.value = emptySet()
            _state.value = TorUi(phase = TorPhase.ERROR)
        }
    }

    private fun doDisconnect() {
        monitor?.cancel(false)
        monitor = null
        val tor = wrapper ?: return
        _state.update { it.copy(phase = TorPhase.STOPPING) }
        try {
            tor.stop()
        } catch (e: Exception) {
            // Nothing more to do: the process is stopped or stopping.
        }
        wrapper = null
        _uploaded.value = emptySet()
        _state.value = TorUi(phase = TorPhase.OFF)
    }

    /** Tells Tor to connect directly or through the bridges of the chosen type. */
    private fun applyStage(tor: TorWrapper, target: BridgeStage, region: BridgeRegion) {
        when (target) {
            BridgeStage.DIRECT -> tor.disableBridges()
            BridgeStage.SNOWFLAKE -> tor.enableBridges(
                circumvention.getBridges(CircumventionProvider.BridgeType.SNOWFLAKE, region.countryCode),
            )
            BridgeStage.CUSTOM -> {
                val lines = customBridges.readLines()
                if (lines.isNullOrEmpty()) throw IllegalStateException("No bridges of your own are saved")
                tor.enableBridges(lines)
            }
            BridgeStage.OBFS4 -> {
                val type = if (region == BridgeRegion.IRAN) {
                    CircumventionProvider.BridgeType.NON_DEFAULT_OBFS4
                } else {
                    CircumventionProvider.BridgeType.DEFAULT_OBFS4
                }
                tor.enableBridges(circumvention.getBridges(type, region.countryCode))
            }
        }
    }

    /** In automatic mode, checks every few seconds whether it is time to try the next way. */
    private fun startMonitor(mode: BridgeMode, region: BridgeRegion) {
        monitor?.cancel(false)
        monitor = null
        if (mode != BridgeMode.AUTO) return
        monitor = scheduler.scheduleWithFixedDelay(
            { control.execute { checkStage(mode, region) } },
            MONITOR_SECONDS,
            MONITOR_SECONDS,
            TimeUnit.SECONDS,
        )
    }

    private fun checkStage(mode: BridgeMode, region: BridgeRegion) {
        val tor = wrapper ?: return
        if (_state.value.phase == TorPhase.CONNECTED) {
            monitor?.cancel(false)
            monitor = null
            return
        }
        val seconds = (SystemClock.elapsedRealtime() - stageSinceMs) / 1000L
        val next = BridgePlanner.nextStage(mode, stage, seconds, customBridges.exists()) ?: return
        try {
            applyStage(tor, next, region)
            stage = next
            stageSinceMs = SystemClock.elapsedRealtime()
            _state.update { it.copy(stage = next, percent = 0) }
        } catch (e: Exception) {
            // Try again at the next check.
        }
    }

    /** Name of the CPU type in the form the wrapper expects (used only when binaries must be extracted). */
    private fun architectureName(): String {
        for (abi in Build.SUPPORTED_ABIS) {
            when {
                abi.startsWith("x86_64") -> return "x86_64_pie"
                abi.startsWith("x86") -> return "x86_pie"
                abi.startsWith("arm64") -> return "arm64_pie"
                abi.startsWith("armeabi") -> return "arm_pie"
            }
        }
        return "arm64_pie"
    }

    companion object {
        /** Local ports of the Tor process (only reachable from this phone). */
        const val SOCKS_PORT = 59050
        const val CONTROL_PORT = 59051
        private const val MONITOR_SECONDS = 5L

        @Volatile
        private var instance: TorManager? = null

        fun get(context: Context): TorManager =
            instance ?: synchronized(this) {
                instance ?: TorManager(context.applicationContext).also { instance = it }
            }
    }
}
