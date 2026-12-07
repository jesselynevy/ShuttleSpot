package com.beg.shuttlespot.feature.auth

// Overview: Defines session view model for the feature auth area of ShuttleSpot.

// Dependencies used by this file.
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.beg.shuttlespot.core.model.AppSession
import com.beg.shuttlespot.data.repository.NotificationRepository
import com.beg.shuttlespot.data.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject

// Defines the session ui state type.
sealed interface SessionUiState {
    // Defines the loading type.
    data object Loading : SessionUiState
    // Defines the ready type.
    data class Ready(val session: AppSession?) : SessionUiState
}

@HiltViewModel
// Defines the session view model type.
class SessionViewModel @Inject constructor(
    private val repository: SessionRepository,
    private val notificationRepository: NotificationRepository,
) : ViewModel() {
    init {
        // Many screens create a SessionViewModel; restore and sync only once per app start.
        if (startupDone.compareAndSet(false, true)) {
            viewModelScope.launch {
                repository.restoreSession()
                runCatching { notificationRepository.syncTokenWithActiveSession() }
            }
        }
    }

    private companion object {
        val startupDone = AtomicBoolean(false)
    }

    val state: StateFlow<SessionUiState> = repository.observeSession()
        .map { SessionUiState.Ready(it) as SessionUiState }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SessionUiState.Loading)

    private val _isLoggingOut = MutableStateFlow(false)
    /** True while sign-out runs, so the screen can grey out the button and show a spinner. */
    val isLoggingOut: StateFlow<Boolean> = _isLoggingOut.asStateFlow()

    private val _signOutError = MutableStateFlow<String?>(null)
    val signOutError: StateFlow<String?> = _signOutError.asStateFlow()

    // Handles the sign out responsibility.
    fun signOut() {
        // Ignore extra taps while a sign-out is already running.
        if (!_isLoggingOut.compareAndSet(false, true)) return
        _signOutError.value = null
        viewModelScope.launch {
            try {
                // Stop receiving this user's route announcements on this phone. Offline this can
                // wait for a connection, so give up after a few seconds and sign out anyway.
                runCatching { withTimeoutOrNull(3_000L) { notificationRepository.clearTopicSubscriptions() } }
                repository.signOut()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _signOutError.value = "Keluar belum berhasil. Coba lagi."
            } finally {
                _isLoggingOut.value = false
            }
        }
    }
}
