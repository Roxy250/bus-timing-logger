package app.bustracker.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel
import app.bustracker.data.TimeFmt
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    vm: AppViewModel,
    onBusStop: () -> Unit,
    onInsideBus: () -> Unit,
    onResume: (String) -> Unit,
    onData: () -> Unit
) {
    val ctx = LocalContext.current
    val active by vm.activeJourney.collectAsStateWithLifecycle()
    val buses by vm.buses.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    // Ask for location only when the user starts recording. Recording works even if they say no.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        pending?.invoke()
        pending = null
    }
    fun withLocation(action: () -> Unit) {
        if (vm.loc.hasPermission()) action()
        else {
            pending = action
            launcher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    AppScaffold(title = "Bus Tracker", onBack = null) { pad ->
        Column(
            Modifier.padding(pad).padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(TimeFmt.dateTime(now), style = MaterialTheme.typography.titleMedium)

            active?.let { j ->
                val bus = buses.firstOrNull { it.id == j.busId }?.label() ?: "Bus"
                val dir = routes.firstOrNull { it.id == j.routeId }?.direction() ?: ""
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Journey in progress", style = MaterialTheme.typography.titleMedium)
                        Text("$bus  ·  $dir\nStarted ${TimeFmt.clock(j.startedAt)}")
                        BigButton("RESUME JOURNEY") { onResume(j.id) }
                    }
                }
            }

            BigButton("Bus Stop", height = 110.dp) { withLocation { vm.startObservation(); onBusStop() } }
            Text("I'm at a stop, watching buses go by", style = MaterialTheme.typography.bodySmall)

            BigButton("Inside Bus", height = 110.dp) { withLocation { vm.warmUpGps(); onInsideBus() } }
            Text("I'm travelling and recording stops", style = MaterialTheme.typography.bodySmall)

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { vm.shareAll(ctx) },
                    modifier = Modifier.weight(1f).height(56.dp)
                ) { Text("Send / Share") }
                OutlinedButton(
                    onClick = onData,
                    modifier = Modifier.weight(1f).height(56.dp)
                ) { Text("My data") }
            }
        }
    }
}
