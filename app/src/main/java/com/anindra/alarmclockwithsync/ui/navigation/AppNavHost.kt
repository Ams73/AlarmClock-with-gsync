package com.anindra.alarmclockwithsync.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.anindra.alarmclockwithsync.ui.account.AccountScreen
import com.anindra.alarmclockwithsync.ui.alarmedit.AlarmEditScreen
import com.anindra.alarmclockwithsync.ui.alarmedit.AlarmEditViewModel
import com.anindra.alarmclockwithsync.ui.alarmlist.AlarmListScreen
import com.anindra.alarmclockwithsync.ui.onboarding.PermissionsScreen
import com.anindra.alarmclockwithsync.ui.settings.SettingsScreen

private object Routes {
    const val LIST = "alarms"
    const val EDIT = "edit?${AlarmEditViewModel.ARG_ID}={${AlarmEditViewModel.ARG_ID}}"
    const val PERMISSIONS = "permissions"
    const val ACCOUNT = "account"
    const val SETTINGS = "settings"

    fun edit(id: String?) = if (id == null) "edit" else "edit?${AlarmEditViewModel.ARG_ID}=$id"
}

private const val RESULT_DELETED_ID = "deleted_alarm_id"

@Composable
fun AppNavHost() {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = Routes.LIST) {
        composable(Routes.LIST) { entry ->
            val deletedId by entry.savedStateHandle.getStateFlow<String?>(RESULT_DELETED_ID, null)
                .collectAsStateWithLifecycle()
            AlarmListScreen(
                deletedAlarmId = deletedId,
                onDeletedHandled = { entry.savedStateHandle[RESULT_DELETED_ID] = null },
                onAdd = { nav.navigate(Routes.edit(null)) },
                onEdit = { nav.navigate(Routes.edit(it)) },
                onOpenPermissions = { nav.navigate(Routes.PERMISSIONS) },
                onOpenAccount = { nav.navigate(Routes.ACCOUNT) },
                onOpenSettings = { nav.navigate(Routes.SETTINGS) },
            )
        }
        composable(
            Routes.EDIT,
            arguments = listOf(
                navArgument(AlarmEditViewModel.ARG_ID) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) {
            AlarmEditScreen(
                onBack = { nav.popBackStack() },
                onDeleted = { id ->
                    nav.previousBackStackEntry?.savedStateHandle?.set(RESULT_DELETED_ID, id)
                    nav.popBackStack()
                },
            )
        }
        composable(Routes.PERMISSIONS) { PermissionsScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.ACCOUNT) { AccountScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { nav.popBackStack() },
                onOpenPermissions = { nav.navigate(Routes.PERMISSIONS) },
            )
        }
    }
}
