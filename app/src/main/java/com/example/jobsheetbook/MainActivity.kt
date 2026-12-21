package com.example.jobsheetbook

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.jobsheetbook.ui.navigation.BottomNavItem
import com.example.jobsheetbook.ui.navigation.JobSheetNavGraph
import com.example.jobsheetbook.ui.navigation.Screen
import com.example.jobsheetbook.ui.theme.*
import dagger.hilt.android.AndroidEntryPoint

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.jobsheetbook.data.local.AppPreferences
import com.example.jobsheetbook.data.local.ThemeMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject
    lateinit var appPreferences: AppPreferences

    private val _pendingNavigation = MutableStateFlow<Long?>(null)
    val pendingNavigation = _pendingNavigation.asStateFlow()

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        // Handle if needed
    }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            try {
                if (ContextCompat.checkSelfPermission(
                        this,
                        android.Manifest.permission.POST_NOTIFICATIONS
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    if (lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) {
                        requestPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
                            override fun onStart(owner: androidx.lifecycle.LifecycleOwner) {
                                owner.lifecycle.removeObserver(this)
                                try {
                                    if (ContextCompat.checkSelfPermission(
                                            this@MainActivity,
                                            android.Manifest.permission.POST_NOTIFICATIONS
                                        ) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        requestPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                } catch (e: Exception) {
                                    android.util.Log.e("MainActivity", "Error launching notification permission onStart", e)
                                }
                            }
                        })
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Error requesting notification permission", e)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)

        enableEdgeToEdge()
        setContent {
            val themeMode by appPreferences.themeMode.collectAsStateWithLifecycle()
            val isDarkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            
            JobSheetBookTheme(darkTheme = isDarkTheme) {
                MainScreen(isDarkTheme = isDarkTheme, activity = this)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val jobId = intent?.getLongExtra("navigate_to_job", -1L) ?: -1L
        if (jobId > 0L) {
            _pendingNavigation.value = jobId
        }
        intent?.removeExtra("navigate_to_job")
    }
    
    fun clearPendingNavigation() {
        _pendingNavigation.value = null
    }
}

@Composable
private fun MainScreen(isDarkTheme: Boolean, activity: MainActivity) {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val context = androidx.compose.ui.platform.LocalContext.current
    val isDebuggable = remember(context) {
        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
    LaunchedEffect(Unit) {
        activity.requestNotificationPermission()
    }

    var crashLogToShow by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(isDebuggable) {
        if (!isDebuggable) return@LaunchedEffect
        val recentTrace = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val prefs = context.getSharedPreferences("crash_prefs", android.content.Context.MODE_PRIVATE)
            val trace = prefs.getString("last_crash_trace", null)
            val time = prefs.getLong("last_crash_time", 0L)
            if (trace != null && (System.currentTimeMillis() - time < 24 * 60 * 60 * 1000L)) trace else null
        }
        if (recentTrace != null) {
            crashLogToShow = recentTrace
        }
    }

    if (crashLogToShow != null) {
        val clearCrashPrefs = {
            context.getSharedPreferences("crash_prefs", android.content.Context.MODE_PRIVATE)
                .edit().remove("last_crash_trace").remove("last_crash_time").apply()
            crashLogToShow = null
        }
        AlertDialog(
            onDismissRequest = { clearCrashPrefs() },
            title = { Text("App Error Detected") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        "The app encountered an error on startup:\n\n${crashLogToShow}",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Crash Log", crashLogToShow))
                    clearCrashPrefs()
                }) {
                    Text("Copy Error & Close")
                }
            },
            dismissButton = {
                TextButton(onClick = { clearCrashPrefs() }) {
                    Text("Dismiss")
                }
            }
        )
    }

    val pendingNav by activity.pendingNavigation.collectAsStateWithLifecycle()
    LaunchedEffect(pendingNav, navBackStackEntry) {
        if (pendingNav != null && navBackStackEntry != null) {
            pendingNav?.let {
                navController.navigate(Screen.Preview.createRoute(it)) {
                    launchSingleTop = true
                }
            }
            activity.clearPendingNavigation()
        }
    }

    // Routes where bottom nav should be visible
    val bottomNavRoutes = remember { BottomNavItem.entries.map { it.route } }

    val showBottomBar = currentRoute in bottomNavRoutes

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 0.dp
                ) {
                    BottomNavItem.entries.forEach { item ->
                        val isSelected = currentRoute == item.route
                        NavigationBarItem(
                            selected = isSelected,
                            onClick = {
                                if (currentRoute != item.route) {
                                    navController.navigate(item.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label
                                )
                            },
                            label = {
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                    )
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.secondary,
                                selectedTextColor = MaterialTheme.colorScheme.secondary,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                indicatorColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.14f)
                            )
                        )
                    }
                }
            }
        }
    ) { padding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            color = MaterialTheme.colorScheme.background
        ) {
            JobSheetNavGraph(navController = navController)
        }
    }
}
