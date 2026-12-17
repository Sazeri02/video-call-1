package app.didar.net

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

class ApiException(val status: Int, val code: String) : IOException("HTTP $status $code")

data class IceServerConfig(val urls: List<String>, val username: String?, val credential: String?)

data class OnlineUser(val id: String, val name: String)

/**
 * Thin client for the Vercel signaling API. Every call is a small JSON POST,
 * which survives proxies and very slow links better than a WebSocket would.
 */
class Api(
    private val baseUrl: () -> String,
    private val id: String,
    private val secret: String,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .pingInterval(0, TimeUnit.SECONDS)
        .build()

    private fun post(path: String, body: JSONObject): JSONObject {
        body.put("id", id).put("secret", secret)
        val request = Request.Builder()
            .url(baseUrl().trimEnd('/') + path)
            .post(body.toString().toRequestBody(JSON))
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { res ->
            val text = res.body?.string().orEmpty()
            val json = try { JSONObject(text) } catch (_: Exception) { JSONObject() }
            if (!res.isSuccessful) throw ApiException(res.code, json.optString("error", "http_${res.code}"))
            return json
        }
    }

    fun register(name: String): List<IceServerConfig> =
        parseIce(post("/api/register", JSONObject().put("name", name)).optJSONArray("iceServers"))

    data class PollResult(val messages: List<JSONObject>, val serverNow: Long)

    fun poll(waitSec: Int, fast: Boolean, ack: Long): PollResult {
        val res = post("/api/poll", JSONObject().put("wait", waitSec).put("fast", fast).put("ack", ack))
        val arr = res.optJSONArray("messages") ?: JSONArray()
        return PollResult((0 until arr.length()).map { arr.getJSONObject(it) }, res.optLong("now"))
    }

    /** Returns whether the recipient is currently online. */
    fun send(to: String, messages: List<JSONObject>): Boolean {
        val res = post("/api/send", JSONObject().put("to", to).put("messages", JSONArray(messages)))
        return res.optBoolean("online", false)
    }

    fun users(): List<OnlineUser> {
        val arr = post("/api/users", JSONObject()).optJSONArray("users") ?: JSONArray()
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            OnlineUser(o.getString("id"), o.getString("name"))
        }
    }

    fun ice(): List<IceServerConfig> = parseIce(post("/api/ice", JSONObject()).optJSONArray("iceServers"))

    fun offline() {
        post("/api/offline", JSONObject())
    }

    companion object {
        private val JSON = "application/json; charset=utf-8".toMediaType()

        fun parseIce(arr: JSONArray?): List<IceServerConfig> {
            if (arr == null) return emptyList()
            return (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val urls = when (val u = o.opt("urls")) {
                    is JSONArray -> (0 until u.length()).map { u.getString(it) }
                    is String -> listOf(u)
                    else -> emptyList()
                }
                if (urls.isEmpty()) null else IceServerConfig(
                    urls,
                    o.optString("username").ifEmpty { null },
                    o.optString("credential").ifEmpty { null },
                )
            }
        }
    }
}
