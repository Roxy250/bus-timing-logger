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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel

@Composable
fun ImportScreen(vm: AppViewModel, onBack: () -> Unit) {
    val plan by vm.importPlan.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.prepareImport(uris)
    }
    DisposableEffect(Unit) { onDispose { vm.clearImport() } }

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
            } else {
                Text("Preview", style = MaterialTheme.typography.titleLarge)
                Text(
                    "${p.totalNew} new records will be added" +
                        (if (p.totalErrors > 0) ", ${p.totalErrors} rows have problems and will be skipped" else ""),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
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
                BigButton("Import ${p.totalNew} records", enabled = p.totalNew > 0) {
                    vm.commitImport(); onBack()
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { vm.clearImport() }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Cancel") }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}
