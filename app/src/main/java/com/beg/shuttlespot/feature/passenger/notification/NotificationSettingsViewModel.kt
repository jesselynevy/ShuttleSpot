package com.beg.shuttlespot.feature.passenger.notification

// Overview: Holds the passenger's announcement-notification setting shown in the Profile tab.

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beg.shuttlespot.data.repository.NotificationRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NotificationSettingsViewModel @Inject constructor(
    private val notifications: NotificationRepository,
) : ViewModel() {
    val announcementsEnabled: StateFlow<Boolean> = notifications.announcementsEnabled

    fun setAnnouncementsEnabled(enabled: Boolean) {
        viewModelScope.launch { notifications.setAnnouncementsEnabled(enabled) }
    }
}
