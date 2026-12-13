package app.bustracker.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel
import app.bustracker.data.Bus
import app.bustracker.data.BusStop
import app.bustracker.data.DupPair
import app.bustracker.data.Duplicates
import app.bustracker.data.Observation
import app.bustracker.data.Route
import app.bustracker.data.TimeFmt
import java.util.Locale

@Composable
private fun ItemCard(
    title: String,
    lines: List<String>,
    onClick: (() -> Unit)? = null,
    actions: @Composable () -> Unit
) {
    Card(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }) {
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            lines.filter { it.isNotBlank() }.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            Row(horizontalArrangement = Arrangement.spacedBy(0.dp)) { actions() }
        }
    }
}

private fun coordText(lat: Double?, lon: Double?, acc: Float? = null): String =
    if (lat == null || lon == null) "No GPS"
    else String.format(Locale.US, "%.5f, %.5f", lat, lon) + (acc?.let { String.format(Locale.US, " (±%.0f m)", it) } ?: "")

/** kind = observations | journeys | buses | stops | routes */
@Composable
fun ListScreen(vm: AppViewModel, kind: String, onOpenJourney: (String) -> Unit, onBack: () -> Unit) {
    val title = when (kind) {
        "observations" -> "Bus observations"
        "journeys" -> "Recorded journeys"
        "buses" -> "Buses"
        "stops" -> "Bus stops"
        else -> "Routes"
    }
    AppScaffold(title = title, onBack = onBack) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).fillMaxSize()) {
            when (kind) {
                "observations" -> ObservationList(vm)
                "journeys" -> JourneyList(vm, onOpenJourney)
                "buses" -> BusList(vm)
                "stops" -> StopList(vm)
                else -> RouteList(vm)
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.ObservationList(vm: AppViewModel) {
    val ctx = LocalContext.current
    val list by vm.observations.collectAsStateWithLifecycle()
    val buses by vm.buses.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    var timeTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }
    var showDupes by rememberSaveable { mutableStateOf(false) }
    // Groups are collapsed unless opened; the most recent stop starts open.
    val open = remember { mutableStateMapOf<String, Boolean>() }

    // One group per stop (names compared ignoring case), most recently seen stop first.
    val groups = remember(list) {
        list.groupBy { it.busStopName.trim().lowercase() }
            .values
            .map { g -> g.sortedByDescending { it.observedAt } }
            .sortedByDescending { it.first().observedAt }
    }
    val window = (if (settings.dupMinutes > 0) settings.dupMinutes else 5) * 60_000L
    val dupCount = remember(list, window) { Duplicates.pairs(list, window).size }

    if (list.isEmpty()) Text("Nothing recorded yet.")
    else OutlinedButton(
        onClick = { showDupes = true },
        modifier = Modifier.fillMaxWidth().height(48.dp)
    ) { Text(if (dupCount > 0) "Check possible duplicates ($dupCount)" else "Check possible duplicates") }

    LazyColumn(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        groups.forEachIndexed { index, group ->
            val stopName = group.first().busStopName
            val key = stopName.trim().lowercase()
            val expanded = open[key] ?: (index == 0)
            item(key = "h_$key") {
                Card(
                    Modifier.fillMaxWidth().clickable { open[key] = !expanded },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stopName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${group.size} ${if (group.size == 1) "bus" else "buses"} · last " +
                                    TimeFmt.dateTime(group.first().observedAt),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(if (expanded) "▾" else "▸", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
            if (expanded) {
                items(group, key = { it.id }) { o: Observation ->
                    ItemCard(
                        title = buses.firstOrNull { it.id == o.busId }?.label() ?: "Unknown bus",
                        lines = listOf(
                            routes.firstOrNull { it.id == o.routeId }?.direction() ?: "",
                            "Passed " + TimeFmt.dateTime(o.observedAt),
                            coordText(o.latitude, o.longitude, o.accuracy)
                        )
                    ) {
                        TextButton(onClick = { vm.shareObservations(ctx, listOf(o), TimeFmt.fileStamp(o.observedAt)) }) { Text("Share") }
                        TextButton(onClick = { timeTarget = o.id }) { Text("Edit time") }
                        TextButton(onClick = { deleteTarget = o.id }) { Text("Delete") }
                    }
                }
            }
        }
    }
    list.firstOrNull { it.id == timeTarget }?.let { o ->
        EditDateTimeDialog(o.observedAt, onDismiss = { timeTarget = null }) { t ->
            vm.setObservationTime(o.id, t); timeTarget = null
        }
    }
    deleteTarget?.let { id ->
        ConfirmDialog("Delete observation?", "This record will be deleted from this phone.",
            onConfirm = { vm.deleteObservation(id); deleteTarget = null },
            onDismiss = { deleteTarget = null })
    }
    if (showDupes) {
        DuplicatesDialog(
            pairs = Duplicates.pairs(list, window),
            windowMinutes = (window / 60_000L).toInt(),
            busLabel = { o -> buses.firstOrNull { it.id == o.busId }?.label() ?: "Unknown bus" },
            direction = { o -> routes.firstOrNull { it.id == o.routeId }?.direction() ?: "" },
            onDelete = { vm.deleteObservation(it) },
            onClose = { showDupes = false }
        )
    }
}

/** Lists look-alike sightings pair by pair. "Close" keeps everything; deleting is always per record. */
@Composable
fun DuplicatesDialog(
    pairs: List<DupPair>,
    windowMinutes: Int,
    busLabel: (Observation) -> String,
    direction: (Observation) -> String,
    onDelete: (String) -> Unit,
    onClose: () -> Unit
) {
    var confirm by remember { mutableStateOf<Observation?>(null) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Possible duplicates") },
        text = {
            if (pairs.isEmpty()) {
                Text("Nothing found. No two sightings of the same bus, direction and stop are within $windowMinutes minutes.")
            } else {
                LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Text(
                            "Same bus, direction and stop within $windowMinutes min. Delete one, or leave both if they are real.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    items(pairs, key = { it.a.id + it.b.id }) { p ->
                        Column {
                            Text(p.a.busStopName, style = MaterialTheme.typography.titleSmall)
                            Text(busLabel(p.a) + " · " + direction(p.a), style = MaterialTheme.typography.bodySmall)
                            listOf(p.a, p.b).forEach { o ->
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(TimeFmt.dateTime(o.observedAt))
                                    TextButton(onClick = { confirm = o }) { Text("Delete") }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
    confirm?.let { o ->
        ConfirmDialog("Delete this sighting?", "${o.busStopName} at ${TimeFmt.dateTime(o.observedAt)} will be deleted.",
            onConfirm = { onDelete(o.id); confirm = null },
            onDismiss = { confirm = null })
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.JourneyList(vm: AppViewModel, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current
    val list by vm.journeys.collectAsStateWithLifecycle()
    val buses by vm.buses.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()
    val allStops by vm.allJourneyStops.collectAsStateWithLifecycle()
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }

    if (list.isEmpty()) Text("No journeys yet.")
    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.id }) { j ->
            ItemCard(
                title = routes.firstOrNull { it.id == j.routeId }?.direction() ?: "Journey",
                lines = listOf(
                    buses.firstOrNull { it.id == j.busId }?.label() ?: "",
                    TimeFmt.dateTime(j.startedAt) + if (j.endedAt == null) "  ·  in progress" else "",
                    "${allStops.count { it.journeyId == j.id }} stops"
                ),
                onClick = { onOpen(j.id) }
            ) {
                TextButton(onClick = { onOpen(j.id) }) { Text("Open") }
                TextButton(onClick = { vm.shareJourney(ctx, j.id) }) { Text("Share") }
                TextButton(onClick = { deleteTarget = j.id }) { Text("Delete") }
            }
        }
    }
    deleteTarget?.let { id ->
        ConfirmDialog("Delete journey?", "This journey and all its stops will be deleted from this phone.",
            onConfirm = { vm.deleteJourney(id); deleteTarget = null },
            onDismiss = { deleteTarget = null })
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.BusList(vm: AppViewModel) {
    val list by vm.buses.collectAsStateWithLifecycle()
    var edit by rememberSaveable { mutableStateOf<String?>(null) } // bus id, or "new"
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }

    Button(onClick = { edit = "new" }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("+ Add bus") }
    LazyColumn(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.id }) { b: Bus ->
            ItemCard(b.label(), listOf(b.description)) {
                TextButton(onClick = { edit = b.id }) { Text("Edit") }
                TextButton(onClick = { deleteTarget = b.id }) { Text("Delete") }
            }
        }
    }
    if (edit != null) {
        val initial = list.firstOrNull { it.id == edit }
        BusDialog(initial, existing = list, onDismiss = { edit = null }) { vm.saveBus(it); edit = null }
    }
    list.firstOrNull { it.id == deleteTarget }?.let { b ->
        ConfirmDialog("Delete bus?", "Delete “${b.label()}” from the bus list?",
            onConfirm = { vm.deleteBus(b); deleteTarget = null },
            onDismiss = { deleteTarget = null })
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.StopList(vm: AppViewModel) {
    val list by vm.stops.collectAsStateWithLifecycle()
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }

    Button(onClick = { edit = "new" }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("+ Add bus stop") }
    LazyColumn(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.id }) { s: BusStop ->
            ItemCard(s.name, listOf(coordText(s.latitude, s.longitude))) {
                TextButton(onClick = { edit = s.id }) { Text("Rename") }
                TextButton(onClick = { deleteTarget = s.id }) { Text("Delete") }
            }
        }
    }
    if (edit != null) {
        val initial = list.firstOrNull { it.id == edit }
        // Renaming keeps the stored GPS coordinates untouched.
        StopDialog(if (initial == null) "Add bus stop" else "Rename bus stop", initial?.name ?: "",
            onDismiss = { edit = null }) { name ->
            vm.saveStop(initial?.copy(name = name) ?: BusStop(name = name)); edit = null
        }
    }
    list.firstOrNull { it.id == deleteTarget }?.let { s ->
        ConfirmDialog("Delete bus stop?", "Delete “${s.name}” from the stop list? Recorded data keeps its stop names.",
            onConfirm = { vm.deleteStop(s); deleteTarget = null },
            onDismiss = { deleteTarget = null })
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.RouteList(vm: AppViewModel) {
    val list by vm.routes.collectAsStateWithLifecycle()
    var edit by rememberSaveable { mutableStateOf<String?>(null) }
    var deleteTarget by rememberSaveable { mutableStateOf<String?>(null) }

    Button(onClick = { edit = "new" }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("+ Add route") }
    LazyColumn(Modifier.weight(1f).padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it.id }) { r: Route ->
            ItemCard(r.direction(), listOf(r.routeName)) {
                TextButton(onClick = { edit = r.id }) { Text("Edit") }
                TextButton(onClick = { deleteTarget = r.id }) { Text("Delete") }
            }
        }
    }
    if (edit != null) {
        val initial = list.firstOrNull { it.id == edit }
        RouteDialog(initial, onDismiss = { edit = null }) { vm.saveRoutes(it); edit = null }
    }
    list.firstOrNull { it.id == deleteTarget }?.let { r ->
        ConfirmDialog("Delete route?", "Delete “${r.direction()}”?",
            onConfirm = { vm.deleteRoute(r); deleteTarget = null },
            onDismiss = { deleteTarget = null })
    }
}
