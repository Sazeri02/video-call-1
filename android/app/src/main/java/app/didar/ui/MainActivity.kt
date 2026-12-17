package app.didar.ui

import android.Manifest
import android.app.NotificationManager
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.didar.DidarApp
import app.didar.R
import app.didar.call.CallManager
import app.didar.data.Peer
import app.didar.service.PresenceService
import app.didar.ui.screens.HomeScreen
import app.didar.ui.screens.OnboardingScreen
import app.didar.ui.screens.SettingsDialog
import app.didar.ui.screens.SettingsValues
import app.didar.ui.theme.DidarTheme

class MainActivity : ComponentActivity() {
    private val app get() = application as DidarApp
    private var registered by mutableStateOf(false)
    private var name by mutableStateOf("")
    private var showSettings by mutableStateOf(false)
    private var batteryOk by mutableStateOf(true)
    private var batteryCardDismissed by mutableStateOf(false)
    private var initialTab by mutableIntStateOf(0)
    private var pendingCall: Pair<List<Peer>, Boolean>? = null

    private val basePermissions = buildList {
        add(Manifest.permission.RECORD_AUDIO)
        add(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
    }.toTypedArray()

    private val onboardingPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        PresenceService.start(this)
    }

    private val callPermissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        val (peers, video) = pendingCall ?: return@registerForActivityResult
        pendingCall = null
        if (granted(Manifest.permission.RECORD_AUDIO)) launchCall(peers, video)
        else Toast.makeText(this, R.string.permission_needed, Toast.LENGTH_LONG).show()
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(PersianContext.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registered = app.prefs.isRegistered
        name = app.prefs.name.orEmpty()
        initialTab = intent.getIntExtra(EXTRA_TAB, 0)
        batteryCardDismissed = getSharedPreferences("ui", MODE_PRIVATE).getBoolean("battery_dismissed", false)
        if (registered) {
            app.signaling.start()
            // After the first frame, so a slow cold start can't miss the
            // foreground-service deadline.
            window.decorView.post { PresenceService.start(this) }
        }
        setContent {
            DidarTheme {
                if (!registered) {
                    OnboardingScreen(onEnter = ::onEnter)
                } else {
                    val connected by app.signaling.connected.collectAsState()
                    val callState by CallManager.state.collectAsState()
                    val log by app.callLog.entries.collectAsState()
                    HomeScreen(
                        myName = name,
                        connected = connected,
                        callState = callState,
                        initialTab = initialTab,
                        loadUsers = { app.signaling.users() },
                        callLog = log,
                        onCall = ::startCall,
                        onReturnToCall = { startActivity(Intent(this, CallActivity::class.java)) },
                        onClearLog = { app.callLog.clear() },
                        onOpenSettings = { showSettings = true },
                        showBatteryCard = !batteryOk && !batteryCardDismissed,
                        onBatteryCard = ::requestBatteryExemption,
                        onDismissBatteryCard = {
                            batteryCardDismissed = true
                            getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("battery_dismissed", true).apply()
                        },
                    )
                    if (showSettings) SettingsDialog(
                        initial = SettingsValues(name, app.prefs.dataSaver, app.prefs.serverUrl),
                        batteryOk = batteryOk,
                        onBattery = ::requestBatteryExemption,
                        onDismiss = { showSettings = false },
                        onSave = ::saveSettings,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        batteryOk = pm.isIgnoringBatteryOptimizations(packageName) && fullScreenAllowed()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    private fun onEnter(n: String) {
        app.prefs.name = n
        name = n
        registered = true
        app.signaling.reRegister()
        app.signaling.start()
        onboardingPermissions.launch(basePermissions)
    }

    private fun saveSettings(v: SettingsValues) {
        showSettings = false
        val changed = v.name != name || v.server.trimEnd('/') != app.prefs.serverUrl
        app.prefs.name = v.name
        app.prefs.dataSaver = v.dataSaver
        app.prefs.serverUrl = v.server
        name = v.name
        if (changed) app.signaling.reRegister()
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun startCall(peers: List<Peer>, video: Boolean) {
        if (CallManager.state.value.inCall) {
            Toast.makeText(this, R.string.already_in_call, Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, CallActivity::class.java))
            return
        }
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (video) add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
        }.filter { !granted(it) }
        if (needed.isNotEmpty()) {
            pendingCall = peers to video
            callPermissions.launch(needed.toTypedArray())
            return
        }
        launchCall(peers, video)
    }

    private fun launchCall(peers: List<Peer>, video: Boolean) {
        if (CallManager.startCall(peers, video)) startActivity(Intent(this, CallActivity::class.java))
    }

    private fun fullScreenAllowed(): Boolean =
        Build.VERSION.SDK_INT < 34 || getSystemService(NotificationManager::class.java).canUseFullScreenIntent()

    @SuppressLint("BatteryLife")
    private fun requestBatteryExemption() {
        // Android 14+: incoming calls need permission to show full screen.
        if (!fullScreenAllowed()) {
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
                return
            } catch (_: Exception) {}
        }
        val pm = getSystemService(POWER_SERVICE) as PowerManager
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        try {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        } catch (_: Exception) {
            try { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    companion object {
        const val EXTRA_TAB = "tab"
    }
}
