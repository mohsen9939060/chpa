package org.pocketpad.app.tor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.pocketpad.app.settings.AppSettings

/** The user's choices about how to reach Tor. */
data class BridgeUi(val mode: BridgeMode, val region: BridgeRegion)

/** Gives the settings screen the Tor state, the connection method and a connect/disconnect switch. */
class TorViewModel(app: Application) : AndroidViewModel(app) {

    private val manager = TorManager.get(app)
    private val settings = AppSettings(app)

    val state: StateFlow<TorUi> = manager.state

    private val _bridge = MutableStateFlow(BridgeUi(settings.bridgeMode, settings.bridgeRegion))
    val bridge: StateFlow<BridgeUi> = _bridge.asStateFlow()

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

    /** A new method only takes effect on a new connection, so a running one is restarted. */
    private fun reconnectIfRunning() {
        when (state.value.phase) {
            TorPhase.STARTING, TorPhase.CONNECTING, TorPhase.CONNECTED -> manager.reconnect()
            else -> Unit
        }
    }
}
