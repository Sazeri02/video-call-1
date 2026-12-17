package app.didar.ui

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The whole app is Persian whatever the phone's language: resources (including
 * those of libraries and the system pickers) resolve to Persian and layouts
 * are right-to-left.
 */
object PersianContext {
    val LOCALE: Locale = Locale.forLanguageTag("fa-IR")

    fun wrap(base: Context): Context {
        val config = Configuration(base.resources.configuration)
        config.setLocale(LOCALE)
        config.setLayoutDirection(LOCALE)
        return base.createConfigurationContext(config)
    }
}
