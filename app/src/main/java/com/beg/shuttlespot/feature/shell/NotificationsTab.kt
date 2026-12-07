package com.beg.shuttlespot.feature.shell

// Overview: Defines notifications tab for the feature shell area of ShuttleSpot.

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.MarkunreadMailbox
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.beg.shuttlespot.core.model.AppNotification
import com.beg.shuttlespot.core.model.NotificationTarget
import com.beg.shuttlespot.feature.passenger.notification.NotificationsViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class NotificationTimeFilter(val label: String) {
    Today("Hari ini"),
    Week("7 hari"),
    All("Semua"),
}

private val TimeFormatter = DateTimeFormatter.ofPattern("HH.mm", Locale.forLanguageTag("id-ID"))
private val DateFormatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.forLanguageTag("id-ID"))

/** Personal/activity notifications are persisted separately from operational announcements. */
@Composable
// Renders the notifications tab UI section.
fun NotificationsTab(
    onOpenTarget: (NotificationTarget) -> Unit = {},
    viewModel: NotificationsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()
    var filterName by rememberSaveable { mutableStateOf(NotificationTimeFilter.All.name) }
    val filter = NotificationTimeFilter.valueOf(filterName)
    var confirmDelete by remember { mutableStateOf(false) }

    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val visible = state.items
        .filter { item ->
            val date = Instant.ofEpochMilli(item.createdAtEpochMillis).atZone(zone).toLocalDate()
            when (filter) {
                NotificationTimeFilter.Today -> date == today
                NotificationTimeFilter.Week -> !date.isBefore(today.minusDays(6))
                NotificationTimeFilter.All -> true
            }
        }
        .sortedByDescending { it.createdAtEpochMillis }
    val groups = visible.groupBy { Instant.ofEpochMilli(it.createdAtEpochMillis).atZone(zone).toLocalDate() }

    // Same top spacing as the Profil tab (status bar + 24 dp), so the two headers line up.
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 24.dp)) {
        // The title sits on the blue wave, which is the same colour in light and dark mode.
        Text(
            "Notifikasi",
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.headlineMedium,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TimeFilterDropdown(filter) { filterName = it.name }
            IconButton(onClick = { confirmDelete = true }, enabled = state.items.isNotEmpty()) {
                Icon(
                    Icons.Outlined.Delete,
                    contentDescription = "Hapus semua notifikasi",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.alpha(if (state.items.isNotEmpty()) 1f else 0.6f),
                )
            }
        }
        if (visible.isEmpty()) {
            EmptyNotifications()
        } else {
            LazyColumn(contentPadding = PaddingValues(vertical = 8.dp)) {
                groups.forEach { (date, dayItems) ->
                    item(key = "header-$date") { DateHeader(dateLabel(date, today)) }
                    items(dayItems.size, key = { dayItems[it].id }) { index ->
                        val notification = dayItems[index]
                        NotificationRow(notification, zone, onClick = {
                            viewModel.markRead(notification.id)
                            onOpenTarget(notification.target)
                        })
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDeleteDialog(
            onConfirm = {
                confirmDelete = false
                viewModel.clear()
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

private fun dateLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Hari ini"
    today.minusDays(1) -> "Kemarin"
    else -> date.format(DateFormatter)
}

@Composable
private fun TimeFilterDropdown(selected: NotificationTimeFilter, onSelect: (NotificationTimeFilter) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        Surface(
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { expanded = true },
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Waktu : ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(selected.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.width(6.dp))
                Icon(Icons.Outlined.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(18.dp))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            NotificationTimeFilter.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        expanded = false
                        onSelect(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun DateHeader(label: String) {
    Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(Modifier.padding(top = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** "Pengumuman <rute>: <judul>" is shown as just the announcement title. */
private fun cleanTitle(title: String): String {
    val match = Regex("^Pengumuman [^:]+: (.+)$", RegexOption.DOT_MATCHES_ALL).find(title)
    return match?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() } ?: title
}

@Composable
// Renders the notification row UI section.
private fun NotificationRow(item: AppNotification, zone: ZoneId, onClick: () -> Unit) {
    val time = Instant.ofEpochMilli(item.createdAtEpochMillis).atZone(zone).toLocalTime().format(TimeFormatter)
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            if (!item.isRead) {
                Box(
                    Modifier.padding(top = 7.dp, end = 6.dp).size(6.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
            Text(
                cleanTitle(item.title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.width(8.dp))
            Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(item.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyNotifications() {
    Column(
        Modifier.fillMaxSize().padding(bottom = 64.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.MarkunreadMailbox,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(96.dp),
        )
        Spacer(Modifier.size(12.dp))
        Text("Belum ada notifikasi", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.size(4.dp))
        Text(
            "Notifikasi kamu akan muncul di sini saat kamu sudah menerima mereka",
            modifier = Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ConfirmDeleteDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 6.dp) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Hapus semua notifikasi", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.size(8.dp))
                Text(
                    "Apakah anda yakin untuk hapus semua notifikasi?",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.size(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onConfirm, modifier = Modifier.weight(1f), shape = RoundedCornerShape(6.dp)) { Text("Iya, hapus") }
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                    ) { Text("Tidak") }
                }
            }
        }
    }
}
