package app.chronoa

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The app's language, picked in settings: English, Swedish, or "" to follow the phone. Every
 * way into the app (activities, receivers, the ring service, widgets) wraps its context with
 * [wrap], so all text comes out in the chosen language.
 */
object Lang {
    val CODES = listOf("", "en", "sv")

    fun wrap(c: Context): Context {
        val code = Store.language(c)
        if (code.isEmpty()) return c
        val conf = Configuration(c.resources.configuration)
        conf.setLocale(Locale(code))
        return c.createConfigurationContext(conf)
    }
}
