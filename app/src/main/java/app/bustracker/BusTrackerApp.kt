package app.bustracker

import androidx.compose.runtime.Composable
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
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                vm,
                onBusStop = { nav.navigate("busstop") },
                onInsideBus = { nav.navigate("inside") },
                onResume = { id -> nav.navigate("journey/$id") },
                onData = { nav.navigate("data") }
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
        composable("import") { ImportScreen(vm, onBack = { nav.popBackStack() }) }
    }
}
