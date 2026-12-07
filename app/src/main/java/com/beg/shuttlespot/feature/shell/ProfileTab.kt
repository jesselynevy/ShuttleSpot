package com.beg.shuttlespot.feature.shell

// Overview: Defines profile tab for the feature shell area of ShuttleSpot.

// Dependencies used by this file.
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ExitToApp
import androidx.compose.material.icons.outlined.DarkMode
// Dependencies used by this file.
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Route
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
// Dependencies used by this file.
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.ui.components.AvatarHeader
import com.beg.shuttlespot.core.ui.components.ProfileBlockGroup
import com.beg.shuttlespot.core.ui.components.ProfileDataBlock
import com.beg.shuttlespot.core.ui.components.ProfileDataBlockActionType
// Dependencies used by this file.
import com.beg.shuttlespot.feature.auth.SessionUiState
import com.beg.shuttlespot.feature.auth.SessionViewModel
import com.beg.shuttlespot.core.ui.components.SimpleScreenColumn
import com.beg.shuttlespot.feature.passenger.home.PassengerHomeUiState
import com.beg.shuttlespot.feature.passenger.home.PassengerHomeViewModel
import com.beg.shuttlespot.feature.passenger.home.PassengerTripStatus
import com.beg.shuttlespot.feature.passenger.notification.NotificationSettingsViewModel
import com.beg.shuttlespot.feature.theme.ThemeViewModel

/** Tab Profil (plan.md layar 18). Sign-out menghapus session; shell lalu mengembalikan pengguna ke auth. */
@Composable
// Renders the profile tab UI section.
fun ProfileTab(
    role: UserRole,
    viewModel: SessionViewModel = hiltViewModel(),
    themeViewModel: ThemeViewModel = hiltViewModel(),
    routeViewModel: PassengerHomeViewModel = hiltViewModel(),
    notificationSettings: NotificationSettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val routeState by routeViewModel.state.collectAsState(initial = PassengerHomeUiState(PassengerTripStatus.NO_ACTIVE_BUS))
    val session = (state as? SessionUiState.Ready)?.session

    val isDarkModeOverride by themeViewModel.isDarkMode.collectAsState()
    val isDarkMode = isDarkModeOverride ?: isSystemInDarkTheme()
    val announcementsEnabled by notificationSettings.announcementsEnabled.collectAsState()
    val isLoggingOut by viewModel.isLoggingOut.collectAsState()
    val signOutError by viewModel.signOutError.collectAsState()
    val grey = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    var confirmSignOut by remember { mutableStateOf(false) }

    // The title sits on the blue wave, so it stays white in light and dark mode.
    SimpleScreenColumn("Profil", titleColor = Color.White) {
        AvatarHeader(
            name = session?.displayName ?: "-",
            role = role,
            isGreeting = false,
            centerContent = true
        )

        Spacer(modifier = Modifier.height(4.dp))

        ProfileBlockGroup("Informasi Pribadi") {
            ProfileDataBlock(
                icon = Icons.Outlined.Person,
                informationTitle = "Email",
                informationData = session?.contact?.takeIf { it.isNotBlank() } ?: "-",
                showDivider = true
            )
            ProfileDataBlock(
                icon = Icons.Outlined.Route,
                informationTitle = "Rute Utama",
                informationData = routeState.primaryRouteName,
                showDivider = true
            )
            ProfileDataBlock(
                icon = Icons.Outlined.DirectionsBus,
                informationTitle = "Halte kamu",
                informationData = routeState.primaryPickupStopName,
                showDivider = false
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        ProfileBlockGroup("Pengaturan") {
            ProfileDataBlock(
                icon = Icons.Outlined.DarkMode,
                informationTitle = "Dark Mode",
                informationData = if (isDarkMode) "Aktif (Mode Gelap)" else "Nonaktif (Mode Terang)",
                actionType = ProfileDataBlockActionType.Switch,
                switchChecked = isDarkMode,
                onSwitchChange = { enabled -> themeViewModel.setDarkMode(enabled) },
                showDivider = role == UserRole.PASSENGER
            )
            if (role == UserRole.PASSENGER) {
                ProfileDataBlock(
                    icon = Icons.Outlined.Notifications,
                    informationTitle = "Notifikasi Pengumuman",
                    informationData = if (announcementsEnabled) "Aktif untuk rute kamu" else "Nonaktif",
                    actionType = ProfileDataBlockActionType.Switch,
                    switchChecked = announcementsEnabled,
                    onSwitchChange = { enabled -> notificationSettings.setAnnouncementsEnabled(enabled) },
                    showDivider = false
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        ProfileBlockGroup("Lainnya") {
            ProfileDataBlock(
                icon = Icons.AutoMirrored.Outlined.ExitToApp,
                informationTitle = "Keluar",
                informationData = when {
                    isLoggingOut -> "Sedang keluar..."
                    signOutError != null -> signOutError.orEmpty()
                    else -> ""
                },
                actionType = ProfileDataBlockActionType.Button,
                onClick = { confirmSignOut = true },
                // Greyed out and not tappable while signing out, so it cannot be tapped twice.
                enabled = !isLoggingOut,
                titleColor = if (isLoggingOut) grey else MaterialTheme.colorScheme.onSurface,
                iconTint = if (isLoggingOut) grey else MaterialTheme.colorScheme.onSurface,
                dataColor = if (!isLoggingOut && signOutError != null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
                trailingContent = if (isLoggingOut) {
                    { CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp) }
                } else null,
                showDivider = false
            )
        }
    }
    if (confirmSignOut) {
        Dialog(onDismissRequest = { confirmSignOut = false }) {
            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
                Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Yakin ingin keluar?", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Kamu harus masuk lagi untuk menggunakan aplikasi.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                confirmSignOut = false
                                viewModel.signOut()
                            },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(6.dp),
                        ) { Text("Iya, keluar") }
                        OutlinedButton(
                            onClick = { confirmSignOut = false },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                        ) { Text("Tidak") }
                    }
                }
            }
        }
    }
}
