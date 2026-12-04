package org.pocketpad.app.onion

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.StateFlow

/** Gives the settings screen the onion address state and its actions. */
class OnionViewModel(app: Application) : AndroidViewModel(app) {

    private val manager = OnionManager.get(app)

    val state: StateFlow<OnionUi> = manager.state

    /** Publishes the address when it is off (or failed) and removes it otherwise. */
    fun toggle() {
        when (state.value.phase) {
            OnionPhase.OFF, OnionPhase.ERROR -> manager.publish()
            OnionPhase.PUBLISHED -> manager.unpublish()
            OnionPhase.PUBLISHING -> Unit
        }
    }

    fun selfTest() = manager.selfTest()
}
