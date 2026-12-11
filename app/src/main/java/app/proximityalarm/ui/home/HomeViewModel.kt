package app.proximityalarm.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.proximityalarm.data.AlarmController
import app.proximityalarm.data.LocationAlarm
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(private val controller: AlarmController) : ViewModel() {
    /** null while loading, so the empty state does not flash on start. */
    val alarms: StateFlow<List<LocationAlarm>?> =
        controller.observeAll().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun turnOn(alarm: LocationAlarm) = viewModelScope.launch { controller.activate(alarm.id) }
    fun turnOff(alarm: LocationAlarm) = viewModelScope.launch { controller.deactivate(alarm.id) }
    fun delete(alarm: LocationAlarm) = viewModelScope.launch { controller.delete(alarm) }
}
