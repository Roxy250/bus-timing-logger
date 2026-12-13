package app.bustracker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.bustracker.ui.NameDialog
import app.bustracker.ui.SettingsScreen
import app.bustracker.ui.greeting
import kotlinx.coroutines.delay
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.bustracker.ui.BusStopScreen
import app.bustracker.ui.DataScreen
import app.bustracker.ui.HomeScreen
import app.bustracker.ui.ImportScreen
import app.bustracker.ui.InsideBusScreen
import app.bustracker.ui.JourneyScreen
import app.bustracker.ui.ListScreen

@Composable
fun BusTrackerApp(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    var splash by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(1000)
        splash = false
    }
    // Greeting splash, only once the name is known (first launch goes straight to the name question).
    if (splash && settings.nameAsked && settings.name.isNotBlank()) {
        Column(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Hello, ${settings.name}", style = MaterialTheme.typography.headlineLarge)
            Text("Bus Tracker", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }
    if (!settings.nameAsked) {
        NameDialog(
            onSave = { n -> vm.updateSettings { it.copy(name = n, nameAsked = true) } },
            onSkip = { vm.updateSettings { it.copy(nameAsked = true) } }
        )
    }
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                vm,
                onBusStop = { nav.navigate("busstop") },
                onInsideBus = { nav.navigate("inside") },
                onResume = { id -> nav.navigate("journey/$id") },
                onData = { nav.navigate("data") },
                onSettings = { nav.navigate("settings") }
            )
        }
        composable("busstop") { BusStopScreen(vm, onDone = { nav.popBackStack() }) }
        composable("inside") {
            InsideBusScreen(
                vm,
                onBack = { nav.popBackStack() },
                onStarted = { id ->
                    nav.navigate("journey/$id") { popUpTo("home") }
                }
            )
        }
        composable("journey/{id}", arguments = listOf(navArgument("id") { type = NavType.StringType })) { entry ->
            JourneyScreen(vm, entry.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
        }
        composable("data") {
            DataScreen(vm, onOpen = { nav.navigate(it) }, onBack = { nav.popBackStack() })
        }
        composable("list/{kind}", arguments = listOf(navArgument("kind") { type = NavType.StringType })) { entry ->
            ListScreen(
                vm,
                kind = entry.arguments?.getString("kind") ?: "observations",
                onOpenJourney = { nav.navigate("journey/$it") },
                onBack = { nav.popBackStack() }
            )
        }
        composable("settings") { SettingsScreen(vm, onBack = { nav.popBackStack() }) }
        composable("import") { ImportScreen(vm, onBack = { nav.popBackStack() }) }
    }
}
