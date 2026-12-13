package app.bustracker.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel
import app.bustracker.data.TimeFmt

@Composable
fun DataScreen(vm: AppViewModel, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val obs by vm.observations.collectAsStateWithLifecycle()
    val journeys by vm.journeys.collectAsStateWithLifecycle()
    val buses by vm.buses.collectAsStateWithLifecycle()
    val stops by vm.stops.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) vm.saveZipTo(uri)
    }

    AppScaffold(title = "My data", onBack = onBack) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row2("Send / Share all data", "One ZIP with all CSV files, through WhatsApp, Gmail, Drive…") { vm.shareAll(ctx) }
            Row2("View bus observations", "${obs.size} recorded") { onOpen("list/observations") }
            Row2("View recorded journeys", "${journeys.size} recorded") { onOpen("list/journeys") }
            Row2("Manage buses", "${buses.size} buses") { onOpen("list/buses") }
            Row2("Manage bus stops", "${stops.size} stops") { onOpen("list/stops") }
            Row2("Manage routes", "${routes.size} routes") { onOpen("list/routes") }
            Row2("Import CSV", "Bus lists, stop lists, routes, observations, journeys") { onOpen("import") }
            Row2("Export CSV to this phone", "Save a ZIP of all CSV files to Files / Downloads") {
                saver.launch("bus_data_${TimeFmt.fileStamp(System.currentTimeMillis())}.zip")
            }
            Text(
                "Sharing never deletes anything. Your records stay on this phone.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun Row2(title: String, sub: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall)
        }
    }
}
