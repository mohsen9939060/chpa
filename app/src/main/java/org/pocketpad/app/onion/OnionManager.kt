package org.pocketpad.app.onion

import android.content.Context
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.pocketpad.app.security.AppLock
import org.pocketpad.app.tor.TorManager
import org.pocketpad.app.tor.TorPhase

/**
 * Publishes this phone's onion service through Tor, keeps its private key sealed on disk and can test
 * the whole path by connecting to its own address through Tor.
 *
 * The service lives only while Tor is connected: Tor removes it when the connection to Tor ends, and the
 * next publish re-creates the same address from the sealed key.
 */
class OnionManager private constructor(context: Context) {

    private val app = context.applicationContext
    private val tor = TorManager.get(app)
    private val store = OnionFileStore(app)
    private val control = Executors.newSingleThreadExecutor()
    private val ioExecutor = Executors.newCachedThreadPool()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(OnionUi())
    val state: StateFlow<OnionUi> = _state.asStateFlow()

    private var listener: OnionListener? = null

    @Volatile
    private var onion: String? = null

    init {
        // Keep the "published to the network" flag in step with Tor's reports.
        scope.launch {
            tor.uploaded.collect { uploaded ->
                val current = onion
                _state.update { it.copy(uploaded = current != null && uploaded.contains(current)) }
            }
        }
        // When Tor goes away, the service is gone too.
        scope.launch {
            tor.state.collect { ui ->
                val phase = ui.phase
                val torGone = phase == TorPhase.OFF || phase == TorPhase.STOPPING || phase == TorPhase.ERROR
                if (torGone && onion != null) control.execute { stopLocal() }
            }
        }
    }

    /** Creates (or restores) the address and publishes it. Needs Tor to be connected and the app unlocked. */
    fun publish() {
        control.execute { doPublish() }
    }

    /** Removes the address from Tor. The sealed key stays, so the same address comes back next time. */
    fun unpublish() {
        control.execute { doUnpublish() }
    }

    /** Closes the local listener without touching Tor (used before a wipe). */
    fun shutdown() {
        control.execute { stopLocal() }
    }

    /** Connects to our own address through Tor and checks the answer. Takes up to a minute and a half. */
    fun selfTest() {
        val address = onion ?: return
        if (_state.value.selfTest == SelfTestState.RUNNING) return
        _state.update { it.copy(selfTest = SelfTestState.RUNNING) }
        ioExecutor.execute {
            val ok = try {
                runPing(address)
            } catch (e: Exception) {
                false
            }
            _state.update { it.copy(selfTest = if (ok) SelfTestState.OK else SelfTestState.FAILED) }
        }
    }

    private fun runPing(address: String): Boolean {
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", TorManager.SOCKS_PORT))
        return Socket(proxy).use { socket ->
            socket.soTimeout = SELF_TEST_TIMEOUT_MS
            // An unresolved address makes Tor resolve the onion name, so nothing is looked up locally.
            socket.connect(InetSocketAddress.createUnresolved("$address.onion", ONION_PORT), SELF_TEST_TIMEOUT_MS)
            val nonce = SelfTestProtocol.newNonce()
            socket.getOutputStream().apply {
                write(SelfTestProtocol.pingLine(nonce).toByteArray(Charsets.UTF_8))
                flush()
            }
            val line = BoundedLineReader.readLine(socket.getInputStream(), SelfTestProtocol.MAX_LINE)
            line != null && SelfTestProtocol.isValidPong(nonce, line)
        }
    }

    private fun doPublish() {
        if (onion != null) return
        val wrapper = tor.wrapperOrNull()
        if (wrapper == null || tor.state.value.phase != TorPhase.CONNECTED) {
            _state.value = OnionUi(phase = OnionPhase.ERROR)
            return
        }
        _state.value = OnionUi(phase = OnionPhase.PUBLISHING)
        var newListener: OnionListener? = null
        try {
            val lock = AppLock.get(app)
            newListener = OnionListener(ioExecutor).also { it.start() }

            val saved = store.read()?.let { blob -> lock.withDataKey { key -> OnionStoreFormat.open(blob, key) } }
            val props = wrapper.publishHiddenService(newListener.port, ONION_PORT, saved?.privateKey)

            if (saved == null) {
                val record = OnionRecord(props.onion, props.privKey)
                val written = lock.withDataKey { key ->
                    store.write(OnionStoreFormat.seal(record, key))
                    true
                }
                if (written != true) {
                    // Without a sealed copy the address would be lost on restart: undo it.
                    wrapper.removeHiddenService(props.onion)
                    throw IOException("The app is locked")
                }
            }
            listener = newListener
            onion = props.onion
            _state.value = OnionUi(
                phase = OnionPhase.PUBLISHED,
                address = props.onion + ".onion",
                uploaded = tor.uploaded.value.contains(props.onion),
            )
        } catch (e: Exception) {
            newListener?.close()
            _state.value = OnionUi(phase = OnionPhase.ERROR)
        }
    }

    private fun doUnpublish() {
        val current = onion ?: return
        try {
            tor.wrapperOrNull()?.removeHiddenService(current)
        } catch (e: Exception) {
            // Tor may already be gone; the service disappears with it.
        }
        stopLocal()
    }

    private fun stopLocal() {
        listener?.close()
        listener = null
        onion = null
        _state.value = OnionUi()
    }

    companion object {
        /** The port other phones connect to (the "virtual" port of the onion service). */
        const val ONION_PORT = 7777
        private const val SELF_TEST_TIMEOUT_MS = 90_000

        @Volatile
        private var instance: OnionManager? = null

        fun get(context: Context): OnionManager =
            instance ?: synchronized(this) {
                instance ?: OnionManager(context.applicationContext).also { instance = it }
            }
    }
}
