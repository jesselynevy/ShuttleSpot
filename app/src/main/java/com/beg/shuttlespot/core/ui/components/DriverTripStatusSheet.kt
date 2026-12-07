package com.beg.shuttlespot.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Route
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.ui.theme.LocalExtendedColors
import com.beg.shuttlespot.core.ui.theme.ShuttleSpotTheme

@Composable
fun DriverTripStatusSheet(
    trip: DriverTripSnapshot,
    isAtNextStop: Boolean,
    actionInProgress: Boolean,
    onAdvanceStop: () -> Unit,
    onFinishTrip: () -> Unit,
    routeName: String = trip.routeId,
    routeDistance: String = "Belum tersedia",
    waitingPassengerCount: Int = trip.waitingPassengerCount,
    boardedPassengerCount: Int = 0,
    currentStopBoardedCount: Int = 0,
    maxCapacity: Int = 50,
    modifier: Modifier = Modifier,
) {
    val finalStopReached = trip.currentStopSequence >= trip.totalStops
    val finalStopArrival = trip.currentStopSequence + 1 >= trip.totalStops && isAtNextStop
    val stopName = if (finalStopReached) trip.currentStopName
        else if (isAtNextStop) trip.nextStopName ?: trip.currentStopName
        else trip.nextStopName

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = LocalExtendedColors.current.groupingColor,
            border = BorderStroke(1.dp, LocalExtendedColors.current.secondary3),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (trip.status == TripLifecycle.ACTIVE) {
                    if (finalStopArrival) {
                        FinalTripSummary(
                            stopName = trip.currentStopName ?: "Universitas Multimedia Nusantara",
                            routeName = routeName,
                            stopsServed = (trip.currentStopSequence + 1).coerceAtMost(trip.totalStops),
                            totalStops = trip.totalStops,
                            routeDistance = routeDistance,
                            boardedPassengerCount = boardedPassengerCount,
                            maxCapacity = maxCapacity,
                        )
                        AppButton(
                            modifier = Modifier.fillMaxWidth(),
                            text = "Selesaikan trip & kirim laporan",
                            enabled = !actionInProgress,
                            onClick = onFinishTrip,
                            variant = ButtonVariant.Primary
                        )
                    } else {
                        NextStopCard(
                            stopName = stopName ?: "Halte berikutnya",
                            isAtNextStop = isAtNextStop,
                            waitingPassengerCount = waitingPassengerCount,
                            currentBusCapacity = boardedPassengerCount,
                            maxBusCapacity = maxCapacity,
                        )
                        if (isAtNextStop) {
                            BoardedPassengerCountCard(passengerCount = currentStopBoardedCount)
                            AppButton(
                                modifier = Modifier.fillMaxWidth(),
                                text = "Berangkat ke halte berikutnya",
                                enabled = !actionInProgress,
                                onClick = onAdvanceStop,
                                variant = ButtonVariant.Primary,
                            )
                        }
                    }

//                    Spacer(modifier = Modifier.height(8.dp))

//                    OutlinedButton(
//                        onClick = onFinishTrip,
//                        enabled = !actionInProgress,
//                        modifier = Modifier.fillMaxWidth(),
//                    ) {
//                        Text("Selesaikan perjalanan")
//                    }
                }
            }
        }
    }
}

@Composable
private fun FinalTripSummary(
    stopName: String,
    routeName: String,
    stopsServed: Int,
    totalStops: Int,
    routeDistance: String,
    boardedPassengerCount: Int = 0,
    maxCapacity: Int = 50,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        NextStopCard(stopName = stopName, isAtNextStop = true, showMetrics = false)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DriverMetric("Durasi trip", "—", Modifier.weight(1f))
            DriverMetric("Kapasitas bus", "$boardedPassengerCount/$maxCapacity", Modifier.weight(1f))
            DriverMetric("Ketepatan waktu", "—", Modifier.weight(1f))
        }
        Text("Ringkasan trip ini", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, LocalExtendedColors.current.secondary3),
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                TripSummaryRow(Icons.Outlined.Route, "Rute", routeName)
                TripSummaryRow(Icons.Outlined.Flag, "Halte dilayani", "$stopsServed halte dari $totalStops")
                TripSummaryRow(Icons.Outlined.Schedule, "Durasi trip", "Belum tersedia")
                TripSummaryRow(Icons.Outlined.DirectionsBus, "Kapasitas bus", "Belum tersedia")
                TripSummaryRow(Icons.Outlined.Schedule, "Ketepatan waktu", "Belum tersedia")
                TripSummaryRow(Icons.Outlined.Groups, "Total penumpang", "Belum tersedia")
                TripSummaryRow(Icons.Outlined.Route, "Jarak rute", routeDistance)
            }
        }
    }
}

@Composable
private fun TripSummaryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun NextStopCard(
    stopName: String,
    isAtNextStop: Boolean,
    showMetrics: Boolean = true,
    waitingPassengerCount: Int = 0,
    currentBusCapacity: Int = 0,
    maxBusCapacity: Int = 50,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                LocalExtendedColors.current.secondary3,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            if (isAtNextStop) "Halte sekarang" else "Halte berikutnya",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stopName ?: "Menunggu perjalanan",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        if (isAtNextStop) "Waktu berhenti" else "ETA",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        if (isAtNextStop) "5:00" else "—",
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }

        if (showMetrics) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DriverMetric("Penumpang menunggu", "$waitingPassengerCount", Modifier.weight(1f))
                DriverMetric("Kapasitas bus", "$currentBusCapacity/$maxBusCapacity", Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun DriverMetric(title: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LocalExtendedColors.current.secondary3),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp).height(40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                title,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun BoardedPassengerCountCard(
    passengerCount: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Penumpang naik di halte ini",
            style = MaterialTheme.typography.titleMedium,
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            border = BorderStroke(
                width = 1.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            ),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface,
            ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = passengerCount.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                Text(
                    text = "Penumpang yang mengonfirmasi\nsudah naik bus",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}


private val previewTrip = DriverTripSnapshot(
    tripId = "preview-trip",
    routeId = "bsd-umn",
    vehicleLabel = "Bus 01",
    status = TripLifecycle.ACTIVE,
    currentStopName = "Halte UMN",
    nextStopName = "Halte Jababeka II",
    currentStopSequence = 2,
    totalStops = 8,
    waitingPassengerCount = 3,
)

@Preview(showBackground = true)
@Composable
// Interactive preview: tap "Mulai Perjalanan" to start, tap the bottom chevron to lengthen/shorten the list.
fun DriverTripStatusSheetPreview() {

    ShuttleSpotTheme {
        var status by remember { mutableStateOf(TripLifecycle.NOT_STARTED) }
        Column(modifier = Modifier.padding(16.dp)) {
            DriverTripStatusSheet(
                trip = previewTrip,
                isAtNextStop = true,
                actionInProgress = false,
                onAdvanceStop = {},
                onFinishTrip = {},
            )
        }
    }
}

@Preview(showBackground = true, name = "Trip tiba di halte terakhir")
@Composable
private fun DriverTripFinalStopSummaryPreview() {
    ShuttleSpotTheme {
        DriverTripStatusSheet(
            trip = previewTrip.copy(
                currentStopName = "Universitas Multimedia Nusantara",
                nextStopName = null,
                currentStopSequence = 7,
                totalStops = 8,
            ),
            isAtNextStop = true,
            actionInProgress = false,
            onAdvanceStop = {},
            onFinishTrip = {},
            routeName = "BSD",
            routeDistance = "12,4 km",
        )
    }
}
