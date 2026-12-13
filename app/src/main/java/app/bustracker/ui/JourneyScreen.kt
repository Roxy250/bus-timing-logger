package app.bustracker.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Button
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel
import app.bustracker.data.JourneyStop
import app.bustracker.data.TimeFmt
import java.util.Locale

/** Live journey recording and, once ended, the review screen. Stops are listed in time order. */
@Composable
fun JourneyScreen(vm: AppViewModel, journeyId: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val journey by remember(journeyId) { vm.journeyFlow(journeyId) }.collectAsStateWithLifecycle(initialValue = null)
    val stops by remember(journeyId) { vm.stopsFlow(journeyId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val buses by vm.buses.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()
    val knownStops by vm.stops.collectAsStateWithLifecycle()
    val status by vm.gpsStatus.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val speed by vm.liveSpeedKmh.collectAsStateWithLifecycle()
    val prompt by vm.stopPrompt.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current

    var nameTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var timeTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    var confirmDeleteJourney by rememberSaveable { mutableStateOf(false) }

    val j = journey
    val active = j != null && j.endedAt == null
    val watching = active && settings.autoStop

    // GPS speed is only read while this screen is visible, the journey is open and the setting is on.
    if (watching) {
        LifecycleResumeEffect(journeyId) {
            vm.startWatch(journeyId)
            onPauseOrDispose { vm.stopWatch() }
        }
        DisposableEffect(Unit) {
            view.keepScreenOn = true
            onDispose { view.keepScreenOn = false }
        }
    }
    LaunchedEffect(prompt?.time) {
        if (prompt != null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
    }

    AppScaffold(title = if (active) "Journey" else "Journey review", onBack = onBack) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).fillMaxSize()) {
            if (j == null) {
                Text("Loading…")
                return@Column
            }
            val bus = buses.firstOrNull { it.id == j.busId }?.label() ?: "Unknown bus"
            val dir = routes.firstOrNull { it.id == j.routeId }?.direction() ?: ""
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(dir, style = MaterialTheme.typography.titleLarge)
                    Text(bus)
                    Text(
                        "Started ${TimeFmt.dateTime(j.startedAt)}" +
                            (j.endedAt?.let { "\nEnded ${TimeFmt.dateTime(it)}" } ?: "\nIn progress"),
                        style = MaterialTheme.typography.bodySmall
                    )
                    gpsText(j.startLat, j.startLon, j.startAcc, "Start GPS")?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                    j.endedAt?.let {
                        Text(
                            gpsText(j.endLat, j.endLon, j.endAcc, "End GPS") ?: "End GPS: not recorded",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
            if (active) {
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    GpsIndicator(status, null)
                    if (watching) {
                        Text(
                            speed?.let { String.format(Locale.US, "Speed: %.0f km/h", it) } ?: "Speed: –",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                }
            }
            prompt?.let { pr ->
                Spacer(Modifier.height(8.dp))
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Bus stopped at ${TimeFmt.clock(pr.time)}. Add a stop?", style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                vm.dismissStopPrompt()
                                // Uses the time and location from when the bus actually stopped.
                                vm.addJourneyStop(journeyId, pr.time, pr.fix) { rowId -> nameTarget = rowId }
                            }) { Text("Add stop") }
                            TextButton(onClick = { vm.dismissStopPrompt() }) { Text("Not a stop") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (stops.isEmpty()) {
                    item { Text("No stops yet. Press + ADD STOP whenever the bus reaches one.") }
                }
                items(stops, key = { it.id }) { s ->
                    StopCard(
                        s,
                        onName = { nameTarget = s.id },
                        onTime = { timeTarget = s.id },
                        onDelete = { deleteTarget = s.id }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))

            if (active) {
                BigButton("+ ADD STOP") {
                    // Time and GPS are captured right here; the name dialog opens straight after.
                    vm.addJourneyStop(journeyId) { rowId -> nameTarget = rowId }
                }
                Spacer(Modifier.height(8.dp))
                BigButton("END JOURNEY", danger = true) { confirmEnd = true }
            } else {
                BigButton("Send / Share journey") { vm.shareJourney(ctx, journeyId) }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { confirmDeleteJourney = true }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("Delete this journey")
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    val nameRow = stops.firstOrNull { it.id == nameTarget }
    if (nameTarget != null && nameRow != null) {
        StopNameDialog(
            current = nameRow.name,
            stops = knownStops,
            lat = nameRow.latitude,
            lon = nameRow.longitude,
            onDismiss = { nameTarget = null },
            onChoose = { name, existing, add ->
                vm.nameJourneyStop(nameRow.id, name, existing, add)
                nameTarget = null
            }
        )
    }
    val timeRow = stops.firstOrNull { it.id == timeTarget }
    if (timeTarget != null && timeRow != null) {
        EditDateTimeDialog(timeRow.eventTime, onDismiss = { timeTarget = null }) { t ->
            vm.setStopTime(timeRow.id, t); timeTarget = null
        }
    }
    deleteTarget?.let { id ->
        ConfirmDialog("Remove stop?", "This stop will be deleted from the journey.",
            onConfirm = { vm.deleteJourneyStop(id); deleteTarget = null },
            onDismiss = { deleteTarget = null })
    }
    if (confirmEnd) {
        ConfirmDialog("End journey?", "The end time and location will be recorded now.", "End journey",
            onConfirm = { vm.endJourney(journeyId); confirmEnd = false },
            onDismiss = { confirmEnd = false })
    }
    if (confirmDeleteJourney) {
        ConfirmDialog("Delete journey?", "This journey and all its stops will be deleted from this phone.",
            onConfirm = { vm.deleteJourney(journeyId); confirmDeleteJourney = false; onBack() },
            onDismiss = { confirmDeleteJourney = false })
    }
}

private fun gpsText(lat: Double?, lon: Double?, acc: Float?, label: String): String? {
    if (lat == null || lon == null) return null
    return String.format(Locale.US, "$label: %.5f, %.5f", lat, lon) +
        (acc?.let { String.format(Locale.US, " (±%.0f m)", it) } ?: "")
}

@Composable
private fun StopCard(s: JourneyStop, onName: () -> Unit, onTime: () -> Unit, onDelete: () -> Unit) {
    val location = when {
        s.latitude != null && s.longitude != null ->
            String.format(Locale.US, "GPS recorded  %.5f, %.5f", s.latitude, s.longitude) +
                (s.accuracy?.let { String.format(Locale.US, " (±%.0f m)", it) } ?: "")
        else -> "Getting location…"
    }
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    s.name.ifBlank { "Unnamed stop – tap Edit name" },
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(TimeFmt.clock(s.eventTime), style = MaterialTheme.typography.titleMedium)
            }
            Text(location, style = MaterialTheme.typography.bodySmall)
            Row {
                TextButton(onClick = onName) { Text("Edit name") }
                TextButton(onClick = onTime) { Text("Edit time") }
                TextButton(onClick = onDelete) { Text("Remove") }
            }
        }
    }
}
