package com.chargewatch.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chargewatch.app.core.model.ThemeMode
import com.chargewatch.app.data.AppContainer
import com.chargewatch.app.ui.components.AppIcons
import com.chargewatch.app.ui.screens.DetailScreen
import com.chargewatch.app.ui.screens.DeepModeScreen
import com.chargewatch.app.ui.screens.DischargeDetailScreen
import com.chargewatch.app.ui.screens.DiagnosticsScreen
import com.chargewatch.app.ui.screens.GuideScreen
import com.chargewatch.app.ui.screens.HistoryScreen
import com.chargewatch.app.ui.screens.LiveScreen
import com.chargewatch.app.ui.screens.SelfTestScreen
import com.chargewatch.app.ui.screens.SettingsScreen
import com.chargewatch.app.ui.screens.SetupDialog
import com.chargewatch.app.ui.theme.ChargeWatchTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {

    private val pendingSessionId = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        val container = (application as ChargeWatchApp).container
        if (container.settings.current.serviceEnabled) {
            container.startMonitoring()
        }
        pendingSessionId.value = intent?.getStringExtra(EXTRA_OPEN_SESSION_ID)

        setContent {
            val settings by container.settings.settings.collectAsStateWithLifecycle()
            val sessionFromNotification by pendingSessionId.collectAsStateWithLifecycle()
            ChargeWatchTheme(themeMode = settings.themeMode) {
                val context = LocalContext.current
                val dark = when (settings.themeMode) {
                    ThemeMode.SYSTEM -> isSystemInDarkTheme()
                    ThemeMode.DARK -> true
                    ThemeMode.LIGHT -> false
                }
                SideEffect {
                    if (settings.keepScreenOn) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = !dark
                    controller.isAppearanceLightNavigationBars = !dark
                }
                ChargeWatchRoot(
                    container = container,
                    initialSessionId = sessionFromNotification,
                    onSessionConsumed = { pendingSessionId.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_SESSION_ID)?.let { pendingSessionId.value = it }
    }

    companion object {
        const val EXTRA_OPEN_SESSION_ID = "open_session_id"
    }
}

@Composable
fun ChargeWatchRoot(
    container: AppContainer,
    initialSessionId: String?,
    onSessionConsumed: () -> Unit,
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var detailSessionId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailDischargeId by rememberSaveable { mutableStateOf<String?>(null) }
    var overlay by rememberSaveable { mutableStateOf<String?>(null) }
    var showSetup by rememberSaveable { mutableStateOf(!container.settings.current.setupDone) }
    val sessions by container.repository.sessions.collectAsStateWithLifecycle()
    val dischargeSessions by container.dischargeRepository.sessions.collectAsStateWithLifecycle()
    val background = MaterialTheme.colorScheme.background

    LaunchedEffect(initialSessionId, sessions.size) {
        val id = initialSessionId ?: return@LaunchedEffect
        if (id.isNotBlank() && sessions.any { it.id == id }) {
            detailSessionId = id
            onSessionConsumed()
        }
    }

    val detail = detailSessionId?.let { id -> sessions.firstOrNull { it.id == id } }
    val dischargeDetail = detailDischargeId?.let { id -> dischargeSessions.firstOrNull { it.id == id } }

    BackHandler(enabled = detailSessionId != null || detailDischargeId != null || overlay != null || showSetup) {
        when {
            showSetup -> showSetup = false
            overlay != null -> overlay = null
            detailSessionId != null -> detailSessionId = null
            detailDischargeId != null -> detailDischargeId = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(background)) {
        when {
            detail != null -> DetailScreen(
                session = detail,
                container = container,
                onBack = { detailSessionId = null },
                onDeleted = { detailSessionId = null },
            )

            dischargeDetail != null -> DischargeDetailScreen(
                session = dischargeDetail,
                container = container,
                onBack = { detailDischargeId = null },
                onDeleted = { detailDischargeId = null },
            )

            overlay == OVERLAY_GUIDE -> GuideScreen(
                container = container,
                onBack = { overlay = null },
            )

            overlay == OVERLAY_DIAGNOSTICS -> DiagnosticsScreen(
                container = container,
                onBack = { overlay = null },
                onOpenSelfTest = { overlay = OVERLAY_SELF_TEST },
            )

            overlay == OVERLAY_SELF_TEST -> SelfTestScreen(
                onBack = { overlay = null },
            )

            overlay == OVERLAY_DEEP -> DeepModeScreen(
                container = container,
                onBack = { overlay = null },
            )

            else -> Scaffold(
                containerColor = background,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.5.dp,
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = { selectedTab = 0 },
                            icon = {
                                Icon(
                                    AppIcons.Bolt,
                                    contentDescription = "实时",
                                    tint = if (selectedTab == 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            label = { Text("实时") },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            ),
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = { selectedTab = 1 },
                            icon = {
                                Icon(
                                    AppIcons.Chart,
                                    contentDescription = "记录",
                                    tint = if (selectedTab == 1) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            label = { Text("记录") },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            ),
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = {
                                Icon(
                                    Icons.Filled.Settings,
                                    contentDescription = "设置",
                                    tint = if (selectedTab == 2) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                            label = { Text("设置") },
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            ),
                        )
                    }
                },
            ) { innerPadding ->
                Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                    when (selectedTab) {
                        0 -> LiveScreen(
                            container = container,
                            onOpenHistory = { selectedTab = 1 },
                            onOpenSession = { detailSessionId = it },
                            onOpenSettings = { selectedTab = 2 },
                            onOpenGuide = { overlay = OVERLAY_GUIDE },
                        )

                        1 -> HistoryScreen(
                            container = container,
                            onOpenSession = { detailSessionId = it },
                            onOpenDischarge = { detailDischargeId = it },
                        )

                        else -> SettingsScreen(
                            container = container,
                            onOpenGuide = { overlay = OVERLAY_GUIDE },
                            onOpenDiagnostics = { overlay = OVERLAY_DIAGNOSTICS },
                            onOpenSelfTest = { overlay = OVERLAY_SELF_TEST },
                            onOpenDeepMode = { overlay = OVERLAY_DEEP },
                            onOpenSetup = { showSetup = true },
                        )
                    }
                }
            }
        }

        if (showSetup) {
            SetupDialog(
                container = container,
                onDone = { showSetup = false },
                onDismiss = { showSetup = false },
            )
        }
    }
}

private const val OVERLAY_GUIDE = "guide"
private const val OVERLAY_DIAGNOSTICS = "diagnostics"
private const val OVERLAY_SELF_TEST = "selftest"
private const val OVERLAY_DEEP = "deep"
