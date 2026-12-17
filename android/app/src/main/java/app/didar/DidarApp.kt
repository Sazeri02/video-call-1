package app.didar

import android.app.Application
import android.content.Intent
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.didar.call.CallManager
import app.didar.call.Phase
import app.didar.data.CallLogStore
import app.didar.data.Prefs
import app.didar.net.Api
import app.didar.net.Signaling
import app.didar.service.CallNotifications
import app.didar.ui.CallActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class DidarApp : Application() {
    lateinit var prefs: Prefs
        private set
    lateinit var signaling: Signaling
        private set
    lateinit var callLog: CallLogStore
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Volatile var inForeground = false
        private set

    override fun attachBaseContext(base: android.content.Context) {
        super.attachBaseContext(app.didar.ui.PersianContext.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        callLog = CallLogStore(this)
        signaling = Signaling(Api({ prefs.serverUrl }, prefs.userId, prefs.secret)) { prefs.name }
        CallNotifications.createChannels(this)
        CallManager.init(this, prefs, signaling, callLog)

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { inForeground = true }
            override fun onStop(owner: LifecycleOwner) { inForeground = false }
        })

        // Open the call screen for incoming calls when the app is visible
        // (otherwise the full-screen notification does it).
        appScope.launch {
            CallManager.state.map { it.phase }.distinctUntilChanged().collect { phase ->
                if (phase == Phase.INCOMING && inForeground) {
                    startActivity(
                        Intent(this@DidarApp, CallActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                }
            }
        }
        if (prefs.isRegistered) signaling.start()
    }
}
