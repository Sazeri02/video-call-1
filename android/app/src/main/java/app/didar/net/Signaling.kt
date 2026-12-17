package app.didar.net

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Keeps a long-poll loop to the server running and delivers incoming messages,
 * and sends outgoing messages in small batches with retries. Designed for
 * flaky, slow mobile networks: no persistent socket, every request is short
 * and idempotent, and the server redelivers until we acknowledge.
 */
class Signaling(private val api: Api, private val nameProvider: () -> String?) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _incoming = MutableSharedFlow<JSONObject>(extraBufferCapacity = 512)
    val incoming: SharedFlow<JSONObject> = _incoming

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected

    private val _iceServers = MutableStateFlow<List<IceServerConfig>>(emptyList())
    val iceServers: StateFlow<List<IceServerConfig>> = _iceServers

    /** True while in a call: the server checks the inbox much more often. */
    @Volatile var fastMode: Boolean = false

    private var pollJob: Job? = null
    private var senderJob: Job? = null
    private val outbox = ConcurrentLinkedQueue<Pair<String, JSONObject>>()
    private val outboxSignal = Channel<Unit>(Channel.CONFLATED)
    private var ack = 0L
    private var registered = false

    fun start() {
        if (pollJob?.isActive == true) return
        pollJob = scope.launch { pollLoop() }
        senderJob = scope.launch { sendLoop() }
    }

    fun stop() {
        pollJob?.cancel()
        senderJob?.cancel()
        _connected.value = false
    }

    /** Re-register (e.g. after a name or server change). */
    fun reRegister() {
        registered = false
        ack = 0
    }

    fun send(to: String, message: JSONObject) {
        outbox.add(to to message)
        outboxSignal.trySend(Unit)
    }

    suspend fun refreshIce(): List<IceServerConfig> {
        val fresh = withContext(Dispatchers.IO) { try { api.ice() } catch (e: Exception) { null } }
        if (!fresh.isNullOrEmpty()) _iceServers.value = fresh
        return _iceServers.value
    }

    fun sendOffline() {
        scope.launch { runCatching { api.offline() } }
    }

    private suspend fun ensureRegistered() {
        if (registered) return
        val name = nameProvider() ?: throw IllegalStateException("no name")
        val ice = api.register(name)
        if (ice.isNotEmpty()) _iceServers.value = ice
        registered = true
    }

    private suspend fun pollLoop() {
        var backoff = 1000L
        while (scope.isActive) {
            try {
                ensureRegistered()
                val res = api.poll(waitSec = if (fastMode) 15 else 20, fast = fastMode, ack = ack)
                _connected.value = true
                backoff = 1000L
                for (m in res.messages) {
                    val seq = m.optLong("seq")
                    if (seq in 1..ack) continue // duplicate redelivery
                    if (seq > ack) ack = seq
                    m.put("_serverNow", res.serverNow)
                    _incoming.emit(m)
                }
            } catch (e: ApiException) {
                Log.w(TAG, "poll failed: ${e.code}")
                if (e.status == 401) registered = false
                _connected.value = false
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(15_000)
            } catch (e: Exception) {
                if (!scope.isActive) return
                Log.w(TAG, "poll error: ${e.message}")
                _connected.value = false
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(if (fastMode) 3_000 else 15_000)
            }
        }
    }

    private suspend fun sendLoop() {
        while (scope.isActive) {
            outboxSignal.receive()
            delay(40) // let ICE candidates etc. accumulate into one request
            while (outbox.isNotEmpty()) {
                val batch = mutableListOf<Pair<String, JSONObject>>()
                while (true) batch.add(outbox.poll() ?: break)
                // Preserve order per recipient.
                val byRecipient = LinkedHashMap<String, MutableList<JSONObject>>()
                batch.forEach { (to, m) -> byRecipient.getOrPut(to) { mutableListOf() }.add(m) }
                for ((to, msgs) in byRecipient) {
                    msgs.chunked(40).forEach { deliver(to, it) }
                }
            }
        }
    }

    private suspend fun deliver(to: String, msgs: List<JSONObject>) {
        var attempt = 0
        val ok = withTimeoutOrNull(45_000) {
            while (true) {
                try {
                    ensureRegistered()
                    api.send(to, msgs)
                    return@withTimeoutOrNull true
                } catch (e: ApiException) {
                    if (e.status == 401) registered = false
                    if (e.status in 400..499 && e.status != 401 && e.status != 429) return@withTimeoutOrNull false
                } catch (e: Exception) {
                    Log.w(TAG, "send error: ${e.message}")
                }
                attempt++
                delay((300L * attempt).coerceAtMost(3000))
            }
            @Suppress("UNREACHABLE_CODE") false
        }
        if (ok != true) Log.w(TAG, "dropped ${msgs.size} message(s) to $to")
    }

    /** Network I/O: always off the main thread. */
    suspend fun users(): List<OnlineUser>? = withContext(Dispatchers.IO) {
        try {
            ensureRegistered()
            api.users()
        } catch (e: Exception) {
            Log.w(TAG, "users: ${e.message}")
            null
        }
    }

    private companion object { const val TAG = "Signaling" }
}
