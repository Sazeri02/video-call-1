package app.didar.ui

import android.Manifest
import android.app.KeyguardManager
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.didar.DidarApp
import app.didar.call.CallManager
import app.didar.call.Phase
import app.didar.service.CallNotifications
import app.didar.ui.screens.CallActions
import app.didar.ui.screens.CallScreen
import app.didar.ui.theme.DidarTheme
import kotlinx.coroutines.launch

/** Incoming / outgoing / in-call screen. Shows over the lock screen and supports picture-in-picture. */
class CallActivity : ComponentActivity() {
    private var inPip by mutableStateOf(false)
    private var acceptAfterPermission = false

    private val permissions = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (acceptAfterPermission) {
            acceptAfterPermission = false
            if (granted(Manifest.permission.RECORD_AUDIO)) CallManager.accept() else CallManager.decline()
        } else if (granted(Manifest.permission.CAMERA)) {
            CallManager.toggleCamera()
        }
    }

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(PersianContext.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        handleIntent(intent)

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                val s = CallManager.state.value
                when {
                    s.phase == Phase.ENDED -> { CallManager.dismissEnded(); finish() }
                    s.phase == Phase.INCOMING -> moveTaskToBack(true) // keep ringing, like a phone
                    s.inCall && !enterPip() -> {
                        startActivity(Intent(this@CallActivity, MainActivity::class.java))
                    }
                }
            }
        })

        val app = application as DidarApp
        setContent {
            DidarTheme(dark = true) {
                val state by CallManager.state.collectAsState()
                LaunchedEffect(state.phase, state.camOn, state.active.any { it.camOn }) {
                    if (state.phase == Phase.IDLE) finishAndRemoveTask()
                    updatePipParams()
                }
                CallScreen(
                    state = state,
                    inPip = inPip,
                    actions = CallActions(
                        accept = ::acceptWithPermissions,
                        decline = { CallManager.decline() },
                        hangup = { CallManager.hangup() },
                        toggleMic = { CallManager.toggleMic() },
                        toggleCamera = {
                            if (!state.camOn && !granted(Manifest.permission.CAMERA)) {
                                permissions.launch(arrayOf(Manifest.permission.CAMERA))
                            } else CallManager.toggleCamera()
                        },
                        switchCamera = { CallManager.switchCamera() },
                        toggleSpeaker = { CallManager.toggleSpeaker() },
                        addParticipant = { CallManager.addParticipant(it) },
                        respondVideo = { ok ->
                            if (ok && !granted(Manifest.permission.CAMERA)) {
                                CallManager.respondVideoRequest(false)
                            } else CallManager.respondVideoRequest(ok)
                        },
                        callAgain = { CallManager.callAgain() },
                        close = { CallManager.dismissEnded() },
                        loadUsers = { app.signaling.users() },
                    ),
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == ACTION_ACCEPT) {
            CallNotifications.cancelIncoming(this)
            // Unlock prompt so the user lands in the call, not on the lock screen.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).requestDismissKeyguard(this, null)
            }
            lifecycleScope.launch { acceptWithPermissions() }
        }
    }

    private fun acceptWithPermissions() {
        if (CallManager.state.value.phase != Phase.INCOMING) return
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (CallManager.state.value.video) add(Manifest.permission.CAMERA)
        }.filter { !granted(it) }
        if (needed.isEmpty()) CallManager.accept()
        else {
            acceptAfterPermission = true
            permissions.launch(needed.toTypedArray())
        }
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun pipAllowed(): Boolean {
        val s = CallManager.state.value
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) &&
            s.inCall && s.phase != Phase.INCOMING && (s.camOn || s.active.any { it.camOn })
    }

    private fun enterPip(): Boolean {
        if (!pipAllowed()) return false
        return try {
            enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(9, 16)).build())
        } catch (_: Exception) {
            false
        }
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                setPictureInPictureParams(
                    PictureInPictureParams.Builder().setAspectRatio(Rational(9, 16)).setAutoEnterEnabled(pipAllowed()).build()
                )
            } catch (_: Exception) {}
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    companion object {
        const val ACTION_ACCEPT = "app.didar.ACCEPT"
        const val ACTION_SHOW = "app.didar.SHOW_CALL"
    }
}
