package app.didar.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class CallDirection { OUTGOING, INCOMING, MISSED, DECLINED }

data class CallLogEntry(
    val id: String,
    val peers: List<Peer>,
    val video: Boolean,
    val direction: CallDirection,
    val startedAt: Long,
    val durationSec: Long,
)

data class Peer(val id: String, val name: String)

/** Simple JSON-file backed call history (the "Calls" tab). */
class CallLogStore(context: Context) {
    private val file = File(context.filesDir, "call_log.json")
    private val _entries = MutableStateFlow(load())
    val entries: StateFlow<List<CallLogEntry>> = _entries

    @Synchronized
    fun add(entry: CallLogEntry) {
        val list = (listOf(entry) + _entries.value.filter { it.id != entry.id }).take(MAX)
        _entries.value = list
        save(list)
    }

    @Synchronized
    fun clear() {
        _entries.value = emptyList()
        save(emptyList())
    }

    private fun load(): List<CallLogEntry> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val peersArr = o.getJSONArray("peers")
                CallLogEntry(
                    id = o.getString("id"),
                    peers = (0 until peersArr.length()).map {
                        val p = peersArr.getJSONObject(it)
                        Peer(p.getString("id"), p.getString("name"))
                    },
                    video = o.getBoolean("video"),
                    direction = CallDirection.valueOf(o.getString("dir")),
                    startedAt = o.getLong("at"),
                    durationSec = o.getLong("dur"),
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun save(list: List<CallLogEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            arr.put(JSONObject().apply {
                put("id", e.id)
                put("peers", JSONArray().apply {
                    e.peers.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) }
                })
                put("video", e.video)
                put("dir", e.direction.name)
                put("at", e.startedAt)
                put("dur", e.durationSec)
            })
        }
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }

    private companion object { const val MAX = 200 }
}
