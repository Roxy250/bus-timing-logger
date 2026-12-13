package app.bustracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel
import app.bustracker.data.Observation
import app.bustracker.data.TimeFmt

@Composable
fun ImportScreen(vm: AppViewModel, onBack: () -> Unit) {
    val plan by vm.importPlan.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.prepareImport(uris)
    }
    DisposableEffect(Unit) { onDispose { vm.clearImport() } }
    val buses by vm.buses.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()
    var reviewing by remember { mutableStateOf(false) }
    // imported observation id -> true when the user chose to skip it
    val skip = remember { mutableStateMapOf<String, Boolean>() }

    AppScaffold(title = "Import CSV", onBack = onBack) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).fillMaxSize()) {
            val p = plan
            if (p == null) {
                Text(
                    "Choose one or more CSV files (or a ZIP made by this app). You will see a preview before anything is saved.",
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                BigButton("Choose files") { picker.launch(arrayOf("*/*")) }
                Spacer(Modifier.height(16.dp))
                Text("Simple lists work too. Minimum columns:", style = MaterialTheme.typography.titleSmall)
                Text("Buses: registration_no, name, description", style = MaterialTheme.typography.bodySmall)
                Text("Bus stops: name, latitude, longitude (coordinates optional)", style = MaterialTheme.typography.bodySmall)
                Text("Routes: origin, destination, route_name (optional)", style = MaterialTheme.typography.bodySmall)
                Text("Exported observations and journeys import with all their columns.", style = MaterialTheme.typography.bodySmall)
            } else if (reviewing) {
                val busList = buses + p.buses
                val routeList = routes + p.routes
                Text("Possible duplicates", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Imported sightings that match one you already have (same bus, direction and stop, close in time). " +
                        "Both are kept unless you choose to skip the imported one.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(p.possibleDuplicates, key = { it.a.id + it.b.id }) { pair ->
                        val imported: Observation = if (pair.b.id in p.newObservationIds) pair.b else pair.a
                        val other: Observation = if (imported === pair.a) pair.b else pair.a
                        val skipped = skip[imported.id] == true
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(imported.busStopName, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    (busList.firstOrNull { it.id == imported.busId }?.label() ?: "") + " · " +
                                        (routeList.firstOrNull { it.id == imported.routeId }?.direction() ?: ""),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text("Imported: " + TimeFmt.dateTime(imported.observedAt))
                                Text(
                                    (if (other.id in p.newObservationIds) "Also imported: " else "You have: ") +
                                        TimeFmt.dateTime(other.observedAt)
                                )
                                if (skipped) {
                                    Button(onClick = { skip[imported.id] = false }) { Text("Skipping imported one – undo") }
                                } else {
                                    OutlinedButton(onClick = { skip[imported.id] = true }) { Text("Skip the imported one") }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                BigButton("Done") { reviewing = false }
                Spacer(Modifier.height(8.dp))
            } else {
                Text("Preview", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${p.totalNew} new records will be added" +
                        (if (p.totalErrors > 0) ", ${p.totalErrors} rows have problems and will be skipped" else ""),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                if (p.possibleDuplicates.isNotEmpty()) {
                    Card(
                        Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "${p.possibleDuplicates.size} possible duplicate sightings",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "By default both copies are kept. You can review them now, or later from " +
                                    "Observations ▸ Check possible duplicates.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(onClick = { reviewing = true }) { Text("Review them now") }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(p.summaries) { s ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(s.fileName, style = MaterialTheme.typography.titleMedium)
                                Text(s.kind?.title ?: "Not recognised", style = MaterialTheme.typography.bodySmall)
                                if (s.kind != null) {
                                    Text("${s.rows} rows · ${s.toImport} new · ${s.duplicates} already here")
                                }
                                s.errors.take(10).forEach { Text(it, color = Color(0xFFC62828), style = MaterialTheme.typography.bodySmall) }
                                if (s.errors.size > 10) {
                                    Text("…and ${s.errors.size - 10} more problems", color = Color(0xFFC62828), style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                val skipIds = skip.filterValues { it }.keys
                val importCount = p.totalNew - p.observations.count { it.id in skipIds }
                BigButton("Import $importCount records", enabled = importCount > 0) {
                    vm.commitImport(skipIds.toSet()); onBack()
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.clearImport() }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Cancel") }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
