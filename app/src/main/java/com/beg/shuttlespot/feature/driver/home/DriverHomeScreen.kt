package com.beg.shuttlespot.feature.driver.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight
import com.beg.shuttlespot.core.ui.components.PengumumanHomeCard
import androidx.core.content.ContextCompat
import com.beg.shuttlespot.BuildConfig
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.beg.shuttlespot.R
import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.Route
import com.beg.shuttlespot.core.model.Stop
import com.beg.shuttlespot.core.model.StopPassengerDemand
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.model.UserRole
import com.beg.shuttlespot.core.model.Vehicle
import com.beg.shuttlespot.core.ui.components.AppButton
import com.beg.shuttlespot.core.ui.components.AvatarHeader
import com.beg.shuttlespot.core.ui.components.ButtonVariant
import com.beg.shuttlespot.core.ui.components.DriverBusStatusCard
import com.beg.shuttlespot.core.ui.components.DriverStopState
import com.beg.shuttlespot.core.ui.components.DriverStopUi
import com.beg.shuttlespot.core.ui.components.DriverStatusStrip
import com.beg.shuttlespot.core.ui.components.FilterDropdown
import com.beg.shuttlespot.feature.auth.SessionUiState
import com.beg.shuttlespot.feature.auth.SessionViewModel

@Composable
fun DriverHomeScreen(
    onLiveTrip: () -> Unit,
    viewModel: DriverHomeViewModel = hiltViewModel(),
    sessionViewModel: SessionViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val routeDetails by viewModel.routeDetails.collectAsState()
    val stopDemands by viewModel.stopDemands.collectAsState()
    val announcements by viewModel.announcements.collectAsState()
    val sessionState by sessionViewModel.state.collectAsState()
    val driverName = (sessionState as? SessionUiState.Ready)?.session?.displayName ?: "Driver"
    val context = LocalContext.current

    var showCreateAnnouncement by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        val locationGranted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        val notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            results[Manifest.permission.POST_NOTIFICATIONS] == true
        if (locationGranted && notificationsGranted) viewModel.startTrip()
    }

    val requestStartTrip: () -> Unit = {
        if (BuildConfig.USE_DEMO_DATA || BuildConfig.USE_DEMO_GPS) {
            // Simulated GPS does not access device location or require a foreground service.
            viewModel.startTrip()
        } else {
            val fineGranted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val coarseGranted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_COARSE_LOCATION,
            ) == PackageManager.PERMISSION_GRANTED
            val notificationGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED

            if ((fineGranted || coarseGranted) && notificationGranted) {
                viewModel.startTrip()
            } else {
                permissionLauncher.launch(buildList {
                    if (!fineGranted) add(Manifest.permission.ACCESS_FINE_LOCATION)
                    if (!coarseGranted) add(Manifest.permission.ACCESS_COARSE_LOCATION)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationGranted) {
                        add(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }.toTypedArray())
            }
        }
    }

    val trip = (state as? DriverHomeUiState.Ready)?.trip
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        AvatarHeader(name = driverName, role = UserRole.DRIVER, avatar = painterResource(R.drawable.avatar))
        DriverStatusStrip(
            dutyStatus = "Bertugas",
            shift = "06:00 - 14:00",
            tripIndex = trip?.currentStopSequence ?: 0,
            tripTotal = trip?.totalStops ?: 0,
        )

        AppButton(
            text = "Buat Pengumuman Rute",
            modifier = Modifier.fillMaxWidth(),
            variant = ButtonVariant.Secondary,
            onClick = { showCreateAnnouncement = true }
        )

//        Button(
//            onClick = { showCreateAnnouncement = true },
//            modifier = Modifier.fillMaxWidth(),
//        ) {
//            Icon(
//                imageVector = Icons.Outlined.Campaign,
//                contentDescription = null,
//                modifier = Modifier.size(20.dp),
//            )
//            Spacer(modifier = Modifier.width(8.dp))
//            Text("Buat Pengumuman Rute")
//        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Pengumuman Rute Terbaru", style = MaterialTheme.typography.titleSmall)
            PengumumanHomeCard(announcements)
        }

        Text("Pantauan Perjalanan Anda", style = MaterialTheme.typography.titleSmall)

        when (val current = state) {
            DriverHomeUiState.Loading -> Text("Memuat perjalanan…")
            is DriverHomeUiState.Error -> {
                Text(current.message, color = MaterialTheme.colorScheme.error)
                OutlinedButton(onClick = viewModel::retry) { Text(stringResource(R.string.driver_retry)) }
            }
            is DriverHomeUiState.Ready -> {
                DriverBusStatusCard(
                    status = current.trip.status,
                    stops = buildDriverStops(
                        trip = current.trip,
                        stops = routeDetails?.stops.orEmpty(),
                        demands = stopDemands,
                    ),
                    nextStopName = current.trip.nextStopName,
                    eta = null,
                    startEnabled = !current.actionInProgress,
                    startLabel = stringResource(R.string.driver_start_trip),
                    onStartTrip = requestStartTrip,
                    onLiveTrip = onLiveTrip,
                )
            }
        }
    }

    if (showCreateAnnouncement) {
        CreateAnnouncementDialog(
            onDismiss = { showCreateAnnouncement = false },
            onSend = { title, body ->
                viewModel.publishAnnouncement(
                    title = title,
                    body = body,
                    onSuccess = { showCreateAnnouncement = false },
                    onError = { showCreateAnnouncement = false },
                )
            },
        )
    }
}

@Composable
fun CreateAnnouncementDialog(
    onDismiss: () -> Unit,
    onSend: (title: String, body: String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isLoading) onDismiss() },
        title = {
            Text(
                text = "Buat Pengumuman Rute",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Pengumuman akan dikirim sebagai notifikasi ke seluruh penumpang di rute ini.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        errorMessage = null
                    },
                    label = { Text("Judul Pengumuman") },
                    placeholder = { Text("e.g. Keterlambatan Bus Rute BSD") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = body,
                    onValueChange = {
                        body = it
                        errorMessage = null
                    },
                    label = { Text("Isi Pengumuman") },
                    placeholder = { Text("Tulis rincian pesan untuk penumpang...") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )

                if (errorMessage != null) {
                    Text(
                        text = errorMessage!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isBlank() || body.isBlank()) {
                        errorMessage = "Judul dan isi pengumuman tidak boleh kosong."
                    } else {
                        isLoading = true
                        onSend(title.trim(), body.trim())
                    }
                },
                enabled = !isLoading && title.isNotBlank() && body.isNotBlank(),
            ) {
                Text(if (isLoading) "Mengirim..." else "Kirim")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                enabled = !isLoading,
            ) {
                Text("Batal")
            }
        },
    )
}


private fun buildDriverStops(
    trip: DriverTripSnapshot,
    stops: List<Stop>,
    demands: List<StopPassengerDemand>,
): List<DriverStopUi> =
    stops.sortedBy { it.sequence }.map { stop ->
        val stopState = when {
            trip.status == TripLifecycle.NOT_STARTED -> DriverStopState.UPCOMING
            stop.sequence < trip.currentStopSequence -> DriverStopState.DONE
            stop.sequence == trip.currentStopSequence -> DriverStopState.CURRENT
            stop.sequence == trip.currentStopSequence + 1 -> DriverStopState.NEXT
            else -> DriverStopState.UPCOMING
        }
        DriverStopUi(
            name = stop.name,
            scheduledTime = stop.scheduledTime ?: "-",
            passengerCount = demands.firstOrNull { it.stopId == stop.id }?.let { it.waitingPassengerCount + it.boardedPassengerCount }
                ?: if (stop.sequence == trip.currentStopSequence + 1) trip.waitingPassengerCount else 0,
            state = stopState,
        )
    }
