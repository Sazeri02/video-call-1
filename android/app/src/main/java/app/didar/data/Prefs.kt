package app.didar.data

import android.content.Context
import android.content.SharedPreferences
import app.didar.BuildConfig
import java.security.SecureRandom
import java.util.UUID

/** Local identity and settings. The user only ever types a name; id + secret are generated. */
class Prefs(context: Context) {
    private val sp: SharedPreferences = context.getSharedPreferences("didar", Context.MODE_PRIVATE)

    val userId: String
        get() = sp.getString(KEY_ID, null) ?: UUID.randomUUID().toString().also {
            sp.edit().putString(KEY_ID, it).apply()
        }

    val secret: String
        get() = sp.getString(KEY_SECRET, null) ?: randomSecret().also {
            sp.edit().putString(KEY_SECRET, it).apply()
        }

    var name: String?
        get() = sp.getString(KEY_NAME, null)
        set(value) = sp.edit().putString(KEY_NAME, value).apply()

    var serverUrl: String
        get() = sp.getString(KEY_SERVER, null)?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_SERVER_URL
        set(value) = sp.edit().putString(KEY_SERVER, value.trim().trimEnd('/')).apply()

    var dataSaver: Boolean
        get() = sp.getBoolean(KEY_DATA_SAVER, false)
        set(value) = sp.edit().putBoolean(KEY_DATA_SAVER, value).apply()

    val isRegistered: Boolean get() = !name.isNullOrBlank()

    private fun randomSecret(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { String.format(java.util.Locale.ROOT, "%02x", it) }
    }

    private companion object {
        const val KEY_ID = "id"
        const val KEY_SECRET = "secret"
        const val KEY_NAME = "name"
        const val KEY_SERVER = "server"
        const val KEY_DATA_SAVER = "data_saver"
    }
}
