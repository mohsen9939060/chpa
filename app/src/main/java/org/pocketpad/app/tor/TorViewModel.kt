package org.pocketpad.app.tor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.pocketpad.app.security.AppLock
import org.pocketpad.app.settings.AppSettings

/** The user's choices about how to reach Tor. [customCount] is the number of saved bridges of their own. */
data class BridgeUi(val mode: BridgeMode, val region: BridgeRegion, val customCount: Int = 0)

/** Result of saving pasted bridge lines. */
sealed interface BridgeSaveResult {
    data object Saved : BridgeSaveResult
    data class Invalid(val error: BridgeError, val line: Int) : BridgeSaveResult
    data object StorageError : BridgeSaveResult
}

/** Gives the settings screen the Tor state, the connection method and a connect/disconnect switch. */
class TorViewModel(app: Application) : AndroidViewModel(app) {

    private val manager = TorManager.get(app)
    private val settings = AppSettings(app)
    private val customStore = CustomBridgeStore(app)

    val state: StateFlow<TorUi> = manager.state

    private val _bridge = MutableStateFlow(BridgeUi(settings.bridgeMode, settings.bridgeRegion))
    val bridge: StateFlow<BridgeUi> = _bridge.asStateFlow()

    init {
        // The saved bridges are sealed with the data key, so they can only be counted while unlocked.
        viewModelScope.launch {
            AppLock.get(app).unlocked.collect { unlocked ->
                val count = if (unlocked) withContext(Dispatchers.IO) { customStore.readLines()?.size ?: 0 } else 0
                _bridge.update { it.copy(customCount = count) }
            }
        }
    }

    /** Connects when Tor is off (or failed) and disconnects otherwise. */
    fun toggle() {
        when (state.value.phase) {
            TorPhase.OFF, TorPhase.ERROR -> manager.connect()
            TorPhase.STARTING, TorPhase.CONNECTING, TorPhase.CONNECTED -> manager.disconnect()
            TorPhase.STOPPING -> Unit
        }
    }

    fun setBridgeMode(mode: BridgeMode) {
        if (mode == _bridge.value.mode) return
        settings.bridgeMode = mode
        _bridge.update { it.copy(mode = mode) }
        reconnectIfRunning()
    }

    fun setBridgeRegion(region: BridgeRegion) {
        if (region == _bridge.value.region) return
        settings.bridgeRegion = region
        _bridge.update { it.copy(region = region) }
        reconnectIfRunning()
    }

    /** Checks and saves pasted bridge lines. [onResult] is called on the main thread. */
    fun saveBridges(text: String, onResult: (BridgeSaveResult) -> Unit) {
        viewModelScope.launch {
            when (val parsed = BridgeLineParser.parse(text)) {
                is ParseResult.Error -> onResult(BridgeSaveResult.Invalid(parsed.error, parsed.line))
                is ParseResult.Ok -> {
                    val saved = withContext(Dispatchers.IO) { customStore.write(parsed.lines) }
                    if (saved) {
                        _bridge.update { it.copy(customCount = parsed.lines.size) }
                        if (_bridge.value.mode == BridgeMode.CUSTOM) reconnectIfRunning()
                        onResult(BridgeSaveResult.Saved)
                    } else {
                        onResult(BridgeSaveResult.StorageError)
                    }
                }
            }
        }
    }

    /** Deletes the saved bridges. If they were the chosen method, goes back to Automatic. */
    fun removeBridges() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { customStore.delete() }
            _bridge.update { it.copy(customCount = 0) }
            if (_bridge.value.mode == BridgeMode.CUSTOM) setBridgeMode(BridgeMode.AUTO)
        }
    }

    /** A new method only takes effect on a new connection, so a running one is restarted. */
    private fun reconnectIfRunning() {
        when (state.value.phase) {
            TorPhase.STARTING, TorPhase.CONNECTING, TorPhase.CONNECTED -> manager.reconnect()
            else -> Unit
        }
    }
}
