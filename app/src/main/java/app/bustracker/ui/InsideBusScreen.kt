package app.bustracker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.AppViewModel

/** Inside Bus setup: choose bus, then direction, then START JOURNEY. */
@Composable
fun InsideBusScreen(vm: AppViewModel, onBack: () -> Unit, onStarted: (String) -> Unit) {
    val buses by vm.buses.collectAsStateWithLifecycle()
    val routes by vm.routes.collectAsStateWithLifecycle()
    val status by vm.gpsStatus.collectAsStateWithLifecycle()

    var step by rememberSaveable { mutableIntStateOf(0) }
    var busId by rememberSaveable { mutableStateOf<String?>(null) }
    var routeId by rememberSaveable { mutableStateOf<String?>(null) }
    var dialog by rememberSaveable { mutableStateOf("") }
    var prefill by rememberSaveable { mutableStateOf("") }
    var starting by rememberSaveable { mutableStateOf(false) }

    // Default direction is the first route in the list (Mangaluru → Karkala unless changed).
    val effectiveRoute = routeId ?: routes.firstOrNull()?.id

    BackHandler(enabled = step == 1) { step = 0 }

    AppScaffold(title = "Inside Bus", onBack = { if (step == 1) step = 0 else onBack() }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).fillMaxSize()) {
            GpsIndicator(status, vm.draft.fix)
            Spacer(Modifier.height(8.dp))
            if (step == 0) {
                Text("Which bus are you on?", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                SearchPicker(
                    items = buses,
                    label = { it.label() },
                    sub = { it.description },
                    selected = { it.id == busId },
                    searchHint = "Search buses",
                    addLabel = "Add new bus",
                    onPick = { b -> busId = b.id; step = 1 },
                    onAdd = { q -> prefill = q; dialog = "bus" },
                    modifier = Modifier.weight(1f)
                )
            } else {
                val bus = buses.firstOrNull { it.id == busId }
                Text(bus?.label() ?: "", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("Which direction?", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(8.dp))
                SearchPicker(
                    items = routes,
                    label = { it.direction() },
                    sub = { it.routeName },
                    selected = { it.id == effectiveRoute },
                    searchHint = "Search routes",
                    addLabel = "Add new route",
                    onPick = { r -> routeId = r.id },
                    onAdd = { dialog = "route" },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.height(8.dp))
                BigButton("START JOURNEY", enabled = !starting && busId != null && effectiveRoute != null) {
                    val b = busId
                    val r = effectiveRoute
                    if (b != null && r != null) {
                        starting = true
                        vm.startJourney(b, r) { id -> onStarted(id) }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    when (dialog) {
        "bus" -> BusDialog(null, prefill, existing = buses, onDismiss = { dialog = "" }) { b ->
            vm.saveBus(b); busId = b.id; dialog = ""; step = 1
        }

        "route" -> RouteDialog(null, onDismiss = { dialog = "" }) { list ->
            vm.saveRoutes(list); routeId = list.first().id; dialog = ""
        }
    }
}
