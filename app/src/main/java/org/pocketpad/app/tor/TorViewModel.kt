package org.pocketpad.app.tor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.StateFlow

/** Gives the settings screen the Tor state and a connect/disconnect switch. */
class TorViewModel(app: Application) : AndroidViewModel(app) {

    private val manager = TorManager.get(app)

    val state: StateFlow<TorUi> = manager.state

    /** Connects when Tor is off (or failed) and disconnects otherwise. */
    fun toggle() {
        when (state.value.phase) {
            TorPhase.OFF, TorPhase.ERROR -> manager.connect()
            TorPhase.STARTING, TorPhase.CONNECTING, TorPhase.CONNECTED -> manager.disconnect()
            TorPhase.STOPPING -> Unit
        }
    }
}
