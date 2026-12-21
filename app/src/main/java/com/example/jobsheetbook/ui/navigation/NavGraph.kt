package com.example.jobsheetbook.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Sell
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.navArgument
import com.example.jobsheetbook.ui.screens.*
import com.example.jobsheetbook.ui.viewmodel.JobViewModel

sealed class Screen(val route: String) {
    object Dashboard : Screen("dashboard")
    object EntryFlow : Screen("entry_flow?jobId={jobId}") {
        fun createRoute(jobId: Long?) = if (jobId != null) "entry_flow?jobId=$jobId" else "entry_flow"
    }
    object EntryForm : Screen("entry_form")
    object Camera : Screen("camera")
    object Scanner : Screen("scanner")
    object Preview : Screen("preview/{jobId}") {
        fun createRoute(jobId: Long) = "preview/$jobId"
    }
    object ChipLevelTracker : Screen("chip_level_tracker")
    object Rates : Screen("rates")
    object Settings : Screen("settings")
    object TrashBin : Screen("trash_bin")
    object WorkCalendar : Screen("work_calendar")
}

enum class BottomNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    Jobs(Screen.Dashboard.route, "Jobs", Icons.Default.Home),
    ChipLevel(Screen.ChipLevelTracker.route, "Chip-Level", Icons.Default.Build),
    Rates(Screen.Rates.route, "Rates", Icons.Default.Sell),
    Settings(Screen.Settings.route, "Settings", Icons.Default.Settings)
}

@Composable
fun JobSheetNavGraph(navController: NavHostController) {
    val safePopBackStack: () -> Unit = {
        val currentState = navController.currentBackStackEntry?.lifecycle?.currentState
        if (currentState == androidx.lifecycle.Lifecycle.State.RESUMED) {
            navController.popBackStack()
        }
    }
    NavHost(navController = navController, startDestination = Screen.Dashboard.route) {
        composable(Screen.Dashboard.route) {
            DashboardScreen(
                onNewJobClick = { navController.navigate(Screen.EntryFlow.createRoute(null)) },
                onJobClick = { jobId -> navController.navigate(Screen.Preview.createRoute(jobId)) }
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                onOpenTrash = { navController.navigate(Screen.TrashBin.route) },
                onOpenWorkCalendar = { navController.navigate(Screen.WorkCalendar.route) }
            )
        }

        composable(Screen.TrashBin.route) {
            TrashBinScreen(onBack = safePopBackStack)
        }

        composable(Screen.WorkCalendar.route) {
            WorkDayCalendarScreen(onBack = safePopBackStack)
        }
        
        composable(Screen.ChipLevelTracker.route) {
            ChipLevelTrackerScreen(
                onBack = safePopBackStack,
                onNavigateToJob = { jobId -> navController.navigate(Screen.Preview.createRoute(jobId)) }
            )
        }

        composable(Screen.Rates.route) {
            RateBookScreen()
        }

        navigation(
            startDestination = Screen.EntryForm.route,
            route = Screen.EntryFlow.route,
            arguments = listOf(
                navArgument("jobId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) {
            composable(Screen.EntryForm.route) { backStackEntry ->
                val parentEntry = remember(backStackEntry) {
                    navController.getBackStackEntry(Screen.EntryFlow.route)
                }
                val viewModel = hiltViewModel<JobViewModel>(parentEntry)
                
                val jobId = parentEntry.arguments?.getString("jobId")?.toLongOrNull()
                LaunchedEffect(jobId) {
                    viewModel.ensureFormInitialized(jobId)
                }
                
                EntryFormScreen(
                    viewModel = viewModel,
                    onSave = { savedId ->
                        if (jobId != null) {
                            if (savedId == jobId) {
                                navController.popBackStack()
                            } else {
                                val popped = navController.popBackStack(Screen.Dashboard.route, false)
                                if (!popped) {
                                    navController.navigate(Screen.Dashboard.route) {
                                        popUpTo(Screen.EntryFlow.route) { inclusive = true }
                                        launchSingleTop = true
                                    }
                                }
                            }
                        } else {
                            val popped = navController.popBackStack(Screen.Dashboard.route, false)
                            if (!popped) {
                                navController.navigate(Screen.Dashboard.route) {
                                    popUpTo(Screen.EntryFlow.route) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        }
                    },
                    onBack = { navController.popBackStack() },
                    onCaptureImages = { navController.navigate(Screen.Camera.route) }
                )
            }
            composable(Screen.Camera.route) {
                val viewModel = hiltViewModel<JobViewModel>(
                    remember(it) { navController.getBackStackEntry(Screen.EntryFlow.route) }
                )
                val context = androidx.compose.ui.platform.LocalContext.current
                CameraScreen(
                    onImageCaptured = { uri ->
                        viewModel.addCapturedImage(uri)
                        navController.popBackStack()
                    },
                    onError = { exc ->
                        android.widget.Toast.makeText(
                            context,
                            "Photo capture failed: ${exc.message ?: "Unknown error"}",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    },
                    onBack = { navController.popBackStack() }
                )
            }
        }

        composable(Screen.Scanner.route) {
            ScannerScreen(
                onQrCodeDetected = { jobIdStr ->
                    val scannedId = jobIdStr.toLongOrNull()
                    if (scannedId != null && scannedId > 0L) {
                        navController.navigate(Screen.Preview.createRoute(scannedId)) {
                            popUpTo(Screen.Scanner.route) { inclusive = true }
                        }
                    } else {
                        safePopBackStack()
                    }
                },
                onBack = safePopBackStack
            )
        }

        composable(
            route = Screen.Preview.route,
            arguments = listOf(navArgument("jobId") { type = NavType.StringType })
        ) { backStackEntry ->
            val jobId = backStackEntry.arguments?.getString("jobId")?.toLongOrNull() ?: 0L
            JobPreviewScreen(
                jobId = jobId,
                onBack = safePopBackStack,
                onEditClick = { id -> 
                    navController.navigate(Screen.EntryFlow.createRoute(id))
                },
                onDeleteClick = { _ ->
                    safePopBackStack()
                }
            )
        }
    }
}
