package org.pocketpad.app.tor

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.briarproject.android.dontkillmelib.wakelock.AndroidWakeLockManagerFactory
import org.briarproject.onionwrapper.AndroidTorWrapper
import org.briarproject.onionwrapper.TorWrapper

/**
 * Starts and stops the Tor client (Briar's onionwrapper) and reports its state.
 *
 * Tor runs as a separate process started from the native library folder. Tor keeps its own state in
 * the app's no-backup folder, so a panic wipe removes it too. All start and stop work runs on one
 * background thread because the wrapper must not start and stop at the same time.
 */
class TorManager private constructor(context: Context) {

    private val app = context.applicationContext as Application
    private val ioExecutor = Executors.newCachedThreadPool()
    private val control = Executors.newSingleThreadExecutor()
    private val eventExecutor: Executor = ContextCompat.getMainExecutor(app)
    private val wakeLockManager = AndroidWakeLockManagerFactory.createAndroidWakeLockManager(app)

    private val _state = MutableStateFlow(TorUi())
    val state: StateFlow<TorUi> = _state.asStateFlow()

    @Volatile
    private var wrapper: TorWrapper? = null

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
        _state.value = TorUi(phase = TorPhase.STARTING)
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
            tor.enableNetwork(true)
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

        @Volatile
        private var instance: TorManager? = null

        fun get(context: Context): TorManager =
            instance ?: synchronized(this) {
                instance ?: TorManager(context.applicationContext).also { instance = it }
            }
    }
}
