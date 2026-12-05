package com.beg.shuttlespot.feature.driver.livetrip

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.beg.shuttlespot.core.model.DriverTripSnapshot
import com.beg.shuttlespot.core.model.TripLifecycle
import com.beg.shuttlespot.core.ui.theme.LocalExtendedColors

@Composable
fun DriverTripStatusSheet(
    trip: DriverTripSnapshot,
    isAtNextStop: Boolean,
    actionInProgress: Boolean,
    onAdvanceStop: () -> Unit,
    onFinishTrip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val finalStopReached = trip.currentStopSequence >= trip.totalStops
    val stopName = if (isAtNextStop) trip.nextStopName ?: trip.currentStopName else trip.nextStopName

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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            if (isAtNextStop) "Halte sekarang" else "Halte berikutnya",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(stopName ?: "Menunggu perjalanan", style = MaterialTheme.typography.titleMedium)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            if (isAtNextStop) "Waktu berhenti" else "ETA",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(if (isAtNextStop) "5:00" else "—", style = MaterialTheme.typography.titleMedium)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DriverMetric("Penumpang menunggu", "0", Modifier.weight(1f))
                    DriverMetric("Kapasitas bus", "0/50", Modifier.weight(1f))
                    DriverMetric("Ketepatan waktu", "Tepat waktu", Modifier.weight(1.2f))
                }

                Button(
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !actionInProgress && trip.status == TripLifecycle.ACTIVE,
                    onClick = if (finalStopReached) onFinishTrip else onAdvanceStop,
                ) {
                    Text(if (finalStopReached) "Selesaikan perjalanan" else "Berangkat ke halte berikutnya")
                }
            }
        }
    }
}

@Composable
private fun DriverMetric(title: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, LocalExtendedColors.current.secondary3),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        }
    }
}
