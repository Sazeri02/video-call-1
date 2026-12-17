package app.didar

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.didar.call.CallState
import app.didar.call.EndReason
import app.didar.call.Notice
import app.didar.call.Participant
import app.didar.call.ParticipantStatus
import app.didar.call.Phase
import app.didar.data.CallDirection
import app.didar.data.CallLogEntry
import app.didar.data.Peer
import app.didar.net.OnlineUser
import app.didar.ui.screens.CallActions
import app.didar.ui.screens.CallScreen
import app.didar.ui.screens.HomeScreen
import app.didar.ui.screens.OnboardingScreen
import app.didar.ui.screens.SettingsScreen
import app.didar.ui.screens.SettingsValues
import app.didar.ui.theme.DidarTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the main screens to PNGs in build/screenshots for visual review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", application = android.app.Application::class)
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun shot(name: String, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent(content)
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val dir = File("build/screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val noop = CallActions({}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, { emptyList() })
    private val sara = Participant("u-sara-1", "سارا", ParticipantStatus.CONNECTED)

    @Test fun onboarding() = shot("01-onboarding") { DidarTheme { OnboardingScreen {} } }

    @Test fun home() = shot("02-home-online") {
        DidarTheme(dark = false) {
            HomeScreen(
                myName = "علی", connected = true, callState = CallState(), initialTab = 0,
                loadUsers = { listOf(OnlineUser("u1", "سارا محمدی"), OnlineUser("u2", "رضا"), OnlineUser("u3", "مریم")) },
                callLog = emptyList(), onCall = { _, _ -> }, onReturnToCall = {}, onClearLog = {}, onOpenSettings = {},
                showBatteryCard = true, onBatteryCard = {}, onDismissBatteryCard = {},
            )
        }
    }

    @Test fun calls() = shot("03-home-calls") {
        val now = System.currentTimeMillis()
        DidarTheme(dark = false) {
            HomeScreen(
                myName = "علی", connected = false, callState = CallState(), initialTab = 1,
                loadUsers = { emptyList() },
                callLog = listOf(
                    CallLogEntry("1", listOf(Peer("u1", "سارا")), true, CallDirection.OUTGOING, now - 60_000, 754),
                    CallLogEntry("2", listOf(Peer("u2", "رضا")), false, CallDirection.MISSED, now - 26 * 3600_000L, 0),
                    CallLogEntry("3", listOf(Peer("u3", "مریم"), Peer("u2", "رضا")), false, CallDirection.INCOMING, now - 9 * 86400_000L, 3700),
                ),
                onCall = { _, _ -> }, onReturnToCall = {}, onClearLog = {}, onOpenSettings = {},
                showBatteryCard = false, onBatteryCard = {}, onDismissBatteryCard = {},
            )
        }
    }

    @Test fun incoming() = shot("04-incoming") {
        DidarTheme(dark = true) {
            CallScreen(
                CallState(phase = Phase.INCOMING, callId = "c", video = true, inviterId = sara.id, inviterName = sara.name,
                    participants = listOf(sara.copy(status = ParticipantStatus.RINGING))),
                false, noop,
            )
        }
    }

    @Test fun outgoing() = shot("05-outgoing") {
        DidarTheme(dark = true) {
            CallScreen(
                CallState(phase = Phase.OUTGOING, callId = "c", outgoing = true, participants = listOf(sara.copy(status = ParticipantStatus.RINGING))),
                false, noop,
            )
        }
    }

    @Test fun activeVoice() = shot("06-active-voice") {
        DidarTheme(dark = true) {
            CallScreen(
                CallState(phase = Phase.ACTIVE, callId = "c", connectedAtMs = System.currentTimeMillis() - 83_000,
                    participants = listOf(sara.copy(micOn = false)), poorConnection = true,
                    notice = Notice(R.string.joined, "رضا")),
                false, noop,
            )
        }
    }

    @Test fun ended() = shot("07-no-answer") {
        DidarTheme(dark = true) {
            CallScreen(
                CallState(phase = Phase.ENDED, endReason = EndReason.NO_ANSWER, outgoing = true, video = true,
                    participants = listOf(sara.copy(status = ParticipantStatus.LEFT))),
                false, noop,
            )
        }
    }

    @Test fun homeDark() = shot("08-home-dark") {
        DidarTheme(dark = true) {
            HomeScreen(
                myName = "علی", connected = true, callState = CallState(phase = Phase.ACTIVE, callId = "c", participants = listOf(sara)),
                initialTab = 0,
                loadUsers = { listOf(OnlineUser("u1", "سارا محمدی"), OnlineUser("u2", "رضا"), OnlineUser("u3", "مریم")) },
                callLog = emptyList(), onCall = { _, _ -> }, onReturnToCall = {}, onClearLog = {}, onOpenSettings = {},
                showBatteryCard = false, onBatteryCard = {}, onDismissBatteryCard = {},
            )
        }
    }

    @Test fun settings() = shot("09-settings") {
        DidarTheme(dark = false) {
            SettingsScreen(SettingsValues("علی", true, "https://video-call-1.vercel.app"), batteryOk = false, onBattery = {}, onDismiss = {}, onSave = {})
        }
    }

    @Test fun emptyHome() = shot("10-home-empty") {
        DidarTheme(dark = false) {
            HomeScreen(
                myName = "علی", connected = true, callState = CallState(), initialTab = 0,
                loadUsers = { emptyList() },
                callLog = emptyList(), onCall = { _, _ -> }, onReturnToCall = {}, onClearLog = {}, onOpenSettings = {},
                showBatteryCard = false, onBatteryCard = {}, onDismissBatteryCard = {},
            )
        }
    }
}
