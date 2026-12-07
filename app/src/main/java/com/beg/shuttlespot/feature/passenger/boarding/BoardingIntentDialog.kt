package com.beg.shuttlespot.feature.passenger.boarding

// Overview: Defines boarding intent dialog for the passenger boarding area of ShuttleSpot.

// Dependencies used by this file.
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.beg.shuttlespot.core.model.BoardingIntentStatus
import com.beg.shuttlespot.core.ui.components.AppButton
import com.beg.shuttlespot.core.ui.components.ButtonVariant
import com.beg.shuttlespot.core.ui.theme.LocalExtendedColors

/**
 * Pop up "Konfirmasi naik bus". Menggantikan layar BoardingIntentScreen lama:
 * tidak ada route baru, cukup tampilkan saat state `showBoardingIntent` true.
 */
@Composable
// Renders the boarding intent dialog UI section.
fun BoardingIntentDialog(
    onDismiss: () -> Unit,
    viewModel: BoardingIntentViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    val confirmed = state.intent?.status in setOf(BoardingIntentStatus.CONFIRMED, BoardingIntentStatus.PENDING_SYNC, BoardingIntentStatus.BOARDED)
    val containerColor = LocalExtendedColors.current.groupingColor

    when {
        state.tripId == null -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = containerColor,
            title = { Text("Konfirmasi naik bus") },
            text = { Text("Tidak ada perjalanan aktif untuk dikonfirmasi.") },
            confirmButton = { AppButton(text = "Tutup", onClick = onDismiss) },
        )

        confirmed -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = containerColor,
            title = { Text(if (state.intent?.status == BoardingIntentStatus.BOARDED) "Konfirmasi naik tersimpan" else "Minat naik tersimpan") },
            text = { Text(state.errorMessage ?: when {
                state.intent?.status == BoardingIntentStatus.PENDING_SYNC -> "Konfirmasi tersimpan di perangkat. Tombol naik aktif setelah sinkronisasi dan bus tiba di halte Anda."
                state.intent?.status == BoardingIntentStatus.BOARDED -> "Anda sudah mengonfirmasi naik bus."
                state.isBusAtPickupStop -> "Bus sudah di halte Anda. Tekan tombol ‘Konfirmasi Sudah Naik Bus’ pada kartu status."
                else -> "Tombol konfirmasi naik akan aktif saat bus tiba di halte pickup Anda."
            }) },
            confirmButton = {
                AppButton(text = "Tutup", onClick = onDismiss)
            },
            dismissButton = {
                AppButton(text = "Tutup", variant = ButtonVariant.Secondary, onClick = onDismiss)
            },
        )

        else -> AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = containerColor,
            title = { Text("Konfirmasi minat naik?") },
            text = { Text(state.errorMessage ?: "Driver akan melihat minat naik Anda. Setelah bus tiba di halte pickup, Anda dapat mengonfirmasi bahwa sudah naik.") },
            confirmButton = {
                // viewModel.confirm() sudah mengabaikan panggilan saat isSubmitting.
                AppButton(text = "Konfirmasi naik Bus hari ini", onClick = { viewModel.confirm(); onDismiss() }, enabled = !state.isSubmitting)
            },
            dismissButton = {
                AppButton(text = "Kembali", variant = ButtonVariant.Secondary, onClick = onDismiss)
            },
        )
    }
}
