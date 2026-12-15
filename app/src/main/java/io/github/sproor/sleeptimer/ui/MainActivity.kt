package io.github.sproor.sleeptimer.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.sproor.sleeptimer.R
import io.github.sproor.sleeptimer.SleepTimerApp
import io.github.sproor.sleeptimer.core.AppIntents
import io.github.sproor.sleeptimer.core.Logx
import io.github.sproor.sleeptimer.setup.SetupItemId
import io.github.sproor.sleeptimer.ui.setup.SetupActions
import io.github.sproor.sleeptimer.ui.setup.SetupScreen
import io.github.sproor.sleeptimer.ui.theme.SleepTimerTheme

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()
    private val status get() = (application as SleepTimerApp).systemStatus

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent bars with light icons: the app is always black.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        Logx.d(
            "MainActivity.onCreate",
            "created",
            "restored" to (savedInstanceState != null),
            "fontScale" to resources.configuration.fontScale,
            "densityDpi" to resources.configuration.densityDpi,
        )
        if (savedInstanceState == null) handleIntent(intent)
        setContent {
            SleepTimerTheme {
                AppContent()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Statuses change in the system settings, so re-check them every time the user comes back.
        viewModel.refreshSetup()
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(AppIntents.EXTRA_OPEN_SETUP, false) == true) {
            Logx.i("MainActivity.handleIntent", "open setup from notification")
            (application as SleepTimerApp).notifications.cancelScreenWarning()
            viewModel.openSetup()
        }
    }

    @Composable
    private fun AppContent() {
        val screen by viewModel.screen.collectAsStateWithLifecycle()
        val uiState by viewModel.uiState.collectAsStateWithLifecycle()
        val setupItems by viewModel.setupItems.collectAsStateWithLifecycle()
        var askedForNotifications by rememberSaveable { mutableStateOf(false) }

        val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            Logx.d("MainActivity.notificationPermission", "result", "granted" to granted)
            viewModel.refreshSetup()
        }
        // From Setup: when the system no longer shows the dialog, go to the app's notification settings.
        val setupNotificationPermission =
            rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                Logx.d("MainActivity.setupNotificationPermission", "result", "granted" to granted)
                val permission = status.notificationPermissionToRequest()
                if (!granted && permission != null && !shouldShowRequestPermissionRationale(permission)) {
                    openOrToast { status.openNotificationSettings(this) }
                }
                viewModel.refreshSetup()
            }

        when (screen) {
            Screen.MAIN -> MainScreen(
                state = uiState,
                setupPending = status.pendingRequiredCount(setupItems),
                onMinutesChange = viewModel::onMinutesChange,
                onCenterClick = {
                    val startingNow = uiState.phase == Phase.IDLE
                    viewModel.onCenterClick()
                    // API 33+: ask once on the first Start. A refusal never blocks the timer.
                    val permission = status.notificationPermissionToRequest()
                    if (startingNow && permission != null && !askedForNotifications) {
                        askedForNotifications = true
                        notificationPermission.launch(permission)
                    }
                },
                onOpenSetup = viewModel::openSetup,
            )
            Screen.SETUP -> {
                BackHandler(onBack = viewModel::closeSetup)
                SetupScreen(
                    items = setupItems,
                    actions = object : SetupActions {
                        override fun onAction(id: SetupItemId) {
                            Logx.i("MainActivity.onSetupAction", "action tapped", "item" to id)
                            when (id) {
                                SetupItemId.NOTIFICATIONS -> {
                                    val permission = status.notificationPermissionToRequest()
                                    if (permission != null) setupNotificationPermission.launch(permission)
                                }
                                SetupItemId.EXACT_ALARMS -> openOrToast { status.openExactAlarmSettings(this@MainActivity) }
                                SetupItemId.LOCK_SERVICE -> openOrToast { status.openLockServiceSettings(this@MainActivity) }
                                SetupItemId.BATTERY -> openOrToast { status.requestIgnoreBatteryOptimizations(this@MainActivity) }
                            }
                        }

                        override fun onOpenAppInfo() {
                            openOrToast { status.openAppInfo(this@MainActivity) }
                        }

                        override fun onOpenUrl(url: String) {
                            openOrToast { status.openUrl(this@MainActivity, url) }
                        }
                    },
                    onBack = viewModel::closeSetup,
                )
            }
        }
    }

    private fun openOrToast(open: () -> Boolean) {
        if (!open()) Toast.makeText(this, R.string.setup_open_failed, Toast.LENGTH_SHORT).show()
    }
}
