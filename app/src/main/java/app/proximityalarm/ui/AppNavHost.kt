package app.proximityalarm.ui

import androidx.compose.runtime.Composable
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.proximityalarm.ui.active.ActiveAlarmScreen
import app.proximityalarm.ui.edit.EditAlarmScreen
import app.proximityalarm.ui.home.HomeScreen
import app.proximityalarm.ui.settings.SettingsScreen

/** home → edit/{id} (0 = new) → back; home → active/{id} for a running alarm; home → settings. */
@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = "home") {
        composable("home") {
            HomeScreen(
                onNewAlarm = { nav.navigate("edit/0") },
                onOpenAlarm = { alarm ->
                    nav.navigate(if (alarm.status.isMonitored) "active/${alarm.id}" else "edit/${alarm.id}")
                },
                onEditAlarm = { id -> nav.navigate("edit/$id") },
                onSettings = { nav.navigate("settings") },
            )
        }
        composable("edit/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            EditAlarmScreen(alarmId = entry.arguments?.getLong("id") ?: 0L, onDone = { nav.popBackStack() })
        }
        composable("active/{id}", arguments = listOf(navArgument("id") { type = NavType.LongType })) { entry ->
            val id = entry.arguments?.getLong("id") ?: 0L
            ActiveAlarmScreen(alarmId = id, onBack = { nav.popBackStack() }, onEdit = { nav.navigate("edit/$id") })
        }
        composable("settings") {
            SettingsScreen(onBack = { nav.popBackStack() })
        }
    }
}
