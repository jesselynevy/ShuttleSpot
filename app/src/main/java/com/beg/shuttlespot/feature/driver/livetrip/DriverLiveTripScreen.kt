package com.beg.shuttlespot.feature.driver.livetrip

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.beg.shuttlespot.core.model.DriverRouteMapState
import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.ui.components.DriverTripStatusSheet
import com.beg.shuttlespot.core.ui.components.OpenStreetMap
import com.beg.shuttlespot.core.ui.theme.CircularShape
import com.beg.shuttlespot.core.ui.theme.LocalExtendedColors
import kotlinx.coroutines.launch

@Composable
fun DriverLiveTripScreen(
    onFinished: () -> Unit,
    onBack: () -> Unit,
    viewModel: DriverLiveTripViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val mapState by viewModel.mapState.collectAsState()
    val ready = state as? DriverLiveTripUiState.Ready

    LaunchedEffect(ready?.trip?.status) {
        if (ready?.trip?.status == TripLifecycle.COMPLETED) onFinished()
    }

    DriverLiveTripContent(
        state = state,
        trip = ready?.trip,
        mapState = mapState,
        actionInProgress = ready?.actionInProgress == true,
        onBack = onBack,
        onRetry = viewModel::retry,
        onAdvanceStop = viewModel::advanceStop,
        onFinishTrip = viewModel::finishTrip,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DriverLiveTripContent(
    state: DriverLiveTripUiState,
    trip: DriverTripSnapshot?,
    mapState: DriverRouteMapState,
    actionInProgress: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onAdvanceStop: () -> Unit,
    onFinishTrip: () -> Unit,
) {
    val sheetState = rememberStandardBottomSheetState(
        initialValue = SheetValue.PartiallyExpanded,
        skipHiddenState = false,
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    val scope = rememberCoroutineScope()
    var focusBusTrigger by remember { mutableIntStateOf(0) }
    val routePath = remember(mapState.path) { mapState.path.map { it.latitude to it.longitude } }

    BottomSheetScaffold(
        scaffoldState = scaffoldState,
        sheetPeekHeight = 270.dp,
        sheetContainerColor = MaterialTheme.colorScheme.background,
        sheetContent = {
            if (trip != null) {
                DriverTripStatusSheet(
                    trip = trip,
                    isAtNextStop = mapState.isAtNextStop,
                    actionInProgress = actionInProgress,
                    onAdvanceStop = onAdvanceStop,
                    onFinishTrip = onFinishTrip,
                    modifier = Modifier.navigationBarsPadding(),
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val message = when (state) {
                        DriverLiveTripUiState.Loading -> "Memuat perjalanan…"
                        DriverLiveTripUiState.NoAssignment -> "Tidak ada perjalanan aktif."
                        is DriverLiveTripUiState.Error -> state.message
                        is DriverLiveTripUiState.Ready -> "Memuat perjalanan…"
                    }
                    Text(message)
                    if (state is DriverLiveTripUiState.Error) {
                        androidx.compose.material3.OutlinedButton(onClick = onRetry) {
                            Text("Coba lagi")
                        }
                    }
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize()) {
            OpenStreetMap(
                modifier = Modifier.fillMaxSize().semantics {
                    contentDescription = "Peta perjalanan driver"
                },
                latitude = mapState.busLocation?.latitude
                    ?: mapState.stops.firstOrNull()?.latitude ?: -6.2561,
                longitude = mapState.busLocation?.longitude
                    ?: mapState.stops.firstOrNull()?.longitude ?: 106.6186,
                markers = mapState.markers,
                routePath = routePath,
                focusBusTrigger = focusBusTrigger,
            )

            Column(
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = LocalExtendedColors.current.groupingColor,
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Kembali")
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("Live Tracking Bus", style = MaterialTheme.typography.labelMedium)
                            Text(
                                mapState.routeName.ifBlank { "Rute perjalanan" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(Modifier.size(48.dp))
                    }
                }

                if (mapState.busLocation != null) {
                    Surface(
                        onClick = { focusBusTrigger++ },
                        modifier = Modifier.align(Alignment.End).size(48.dp),
                        shape = CircularShape,
                        color = LocalExtendedColors.current.groupingColor,
                        shadowElevation = 4.dp,
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Outlined.MyLocation,
                                contentDescription = "Fokus ke posisi bus",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            if (sheetState.currentValue == SheetValue.Hidden) {
                Surface(
                    onClick = { scope.launch { sheetState.partialExpand() } },
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                        .padding(bottom = 16.dp),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = LocalExtendedColors.current.groupingColor,
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = null)
                        Text("Lihat status perjalanan")
                    }
                }
            }
        }
    }
}
