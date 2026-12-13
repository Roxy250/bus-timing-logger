package app.bustracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel
import app.bustracker.data.BusStop
import app.bustracker.data.Observation
import app.bustracker.data.TimeFmt
import java.util.Locale

/** Bus Stop wizard: stop → bus → direction → time → saved. All state is kept in vm.draft. */
@Composable
fun BusStopScreen(vm: AppViewModel, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val d = vm.draft
    val buses by vm.buses.collectAsStateWithLifecycle()
    val stops by vm.stops.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()
    val status by vm.gpsStatus.collectAsStateWithLifecycle()

    var step by rememberSaveable { mutableIntStateOf(0) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var prefill by rememberSaveable { mutableStateOf("") }
    var saved by remember { mutableStateOf<Observation?>(null) }
    var dupOf by remember { mutableStateOf<Observation?>(null) }

    BackHandler(enabled = step in 1..3) { step-- }
    val title = when (step) {
        0 -> "Step 1 of 4 · Bus stop"
        1 -> "Step 2 of 4 · Which bus?"
        2 -> "Step 3 of 4 · Direction"
        3 -> "Step 4 of 4 · Time"
        else -> "Saved"
    }

    AppScaffold(title = "Bus Stop", onBack = { if (step in 1..3) step-- else onDone() }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).fillMaxSize()) {
            GpsIndicator(status, d.fix)
            Text(
                "Location captured at ${TimeFmt.clock(d.capturedAt)}" +
                    (d.fix?.let { String.format(Locale.US, "  ·  %.5f, %.5f", it.lat, it.lon) } ?: ""),
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(8.dp))
            Text(title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))

            when (step) {
                0 -> {
                    val fix = d.fix
                    val sorted = remember(stops, fix) {
                        if (fix == null) stops else stops.sortedBy { it.distanceFrom(fix.lat, fix.lon) ?: Float.MAX_VALUE }
                    }
                    val nearby = remember(sorted, fix) {
                        if (fix == null) emptyList()
                        else sorted.filter { (it.distanceFrom(fix.lat, fix.lon) ?: Float.MAX_VALUE) < 300f }.take(3)
                    }
                    if (nearby.isNotEmpty()) {
                        Text("Suggested (nearest to you)", style = MaterialTheme.typography.labelLarge)
                        nearby.forEach { s ->
                            FilledTonalButton(
                                onClick = { d.stopId = s.id; d.stopName = s.name; step = 1 },
                                modifier = Modifier.fillMaxWidth().height(56.dp).padding(vertical = 2.dp)
                            ) { Text("${s.name}  ·  ${formatDistance(s.distanceFrom(fix!!.lat, fix.lon) ?: 0f)}") }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    SearchPicker(
                        items = sorted,
                        label = { it.name },
                        sub = { s -> fix?.let { f -> s.distanceFrom(f.lat, f.lon)?.let(::formatDistance) } ?: "" },
                        selected = { it.id == d.stopId },
                        searchHint = "Search bus stops",
                        addLabel = "Add new stop",
                        onPick = { s -> d.stopId = s.id; d.stopName = s.name; step = 1 },
                        onAdd = { q -> prefill = q; dialog = "stop" },
                        modifier = Modifier.weight(1f)
                    )
                }

                1 -> SearchPicker(
                    items = buses,
                    label = { it.label() },
                    sub = { it.description },
                    selected = { it.id == d.busId },
                    searchHint = "Search buses",
                    addLabel = "Add new bus",
                    onPick = { b -> d.busId = b.id; step = 2 },
                    onAdd = { q -> prefill = q; dialog = "bus" },
                    modifier = Modifier.weight(1f)
                )

                2 -> SearchPicker(
                    items = routes,
                    label = { it.direction() },
                    sub = { it.routeName },
                    selected = { it.id == d.routeId },
                    searchHint = "Search routes",
                    addLabel = "Add new route",
                    onPick = { r -> d.routeId = r.id; step = 3 },
                    onAdd = { dialog = "route" },
                    modifier = Modifier.weight(1f)
                )

                3 -> Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Stop: ${d.stopName}", style = MaterialTheme.typography.titleMedium)
                            Text("Bus: ${buses.firstOrNull { it.id == d.busId }?.label() ?: ""}")
                            Text("Direction: ${routes.firstOrNull { it.id == d.routeId }?.direction() ?: ""}")
                        }
                    }
                    Text("When did the bus pass?", style = MaterialTheme.typography.titleMedium)
                    Text(TimeFmt.dateTime(d.observedAt), style = MaterialTheme.typography.headlineSmall)
                    OutlinedButton(onClick = { dialog = "time" }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Change time / date")
                    }
                    OutlinedButton(
                        onClick = { d.observedAt = System.currentTimeMillis() },
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) { Text("Use current time") }
                    Spacer(Modifier.weight(1f))
                    BigButton("SAVE") {
                        vm.findDuplicate { dup ->
                            if (dup == null) vm.saveObservation { obs -> saved = obs; step = 4 }
                            else { dupOf = dup; dialog = "dup" }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }

                else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("✓ Saved", style = MaterialTheme.typography.titleLarge)
                            Text("${d.stopName} · ${TimeFmt.clock(saved?.observedAt ?: d.observedAt)}")
                            Text(buses.firstOrNull { it.id == saved?.busId }?.label() ?: "")
                            Text(routes.firstOrNull { it.id == saved?.routeId }?.direction() ?: "")
                        }
                    }
                    BigButton("Record another bus") { vm.recordAnother(); saved = null; step = 1 }
                    OutlinedButton(
                        onClick = { saved?.let { vm.shareObservations(ctx, listOf(it), TimeFmt.fileStamp(it.observedAt)) } },
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                    ) { Text("Send / Share this observation") }
                    OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Done") }
                }
            }
        }
    }

    when (dialog) {
        "stop" -> StopDialog("Add new bus stop", prefill, onDismiss = { dialog = "" }) { name ->
            // The stop is created with the GPS fix captured when this screen opened.
            val s = BusStop(name = name, latitude = d.fix?.lat, longitude = d.fix?.lon)
            vm.saveStop(s)
            d.stopId = s.id; d.stopName = s.name
            dialog = ""; step = 1
        }

        "bus" -> BusDialog(null, prefill, existing = buses, onDismiss = { dialog = "" }) { b ->
            vm.saveBus(b); d.busId = b.id; dialog = ""; step = 2
        }

        "route" -> RouteDialog(null, onDismiss = { dialog = "" }) { list ->
            vm.saveRoutes(list); d.routeId = list.first().id; dialog = ""; step = 3
        }

        "dup" -> dupOf?.let { dup ->
            ConfirmDialog(
                title = "Already recorded?",
                text = "You already recorded this bus at ${d.stopName} at ${TimeFmt.clock(dup.observedAt)}. " +
                    "Add this one anyway?",
                confirmLabel = "Add anyway",
                onConfirm = { dialog = ""; vm.saveObservation { obs -> saved = obs; step = 4 } },
                onDismiss = { dialog = "" }
            )
        }

        "time" -> EditDateTimeDialog(d.observedAt, onDismiss = { dialog = "" }) { t ->
            d.observedAt = t; dialog = ""
        }
    }
}
