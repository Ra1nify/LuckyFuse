package io.github.ra1nify.luckyfuse.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.Build
import java.util.Locale

/** Per-app language helper for API < 33 mirroring and API 33+ LocaleManager. */
object LocaleHelper {

    private const val PREFS_NAME = "app_locale_mirror"
    private const val KEY_TAG = "tag"

    fun applyLocale(context: Context, tag: String) {
        if (tag.isBlank()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching {
                val lm = context.getSystemService(android.app.LocaleManager::class.java)
                    ?: return@runCatching
                lm.applicationLocales = android.os.LocaleList.forLanguageTags(tag)
            }
        } else {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_TAG, tag)
                .apply()
            findActivity(context)?.recreate()
        }
    }

    /** Wraps [base] with the mirrored locale on API < 33; returns [base] unchanged otherwise. */
    fun wrapForLocale(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = base.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_TAG, null)
            ?.takeIf { it.isNotBlank() }
            ?: return base
        val config = Configuration(base.resources.configuration)
        config.setLocale(Locale.forLanguageTag(tag))
        return base.createConfigurationContext(config)
    }

    private fun findActivity(context: Context): Activity? {
        var ctx: Context? = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }
}

fun Context.applyLocale(tag: String) = LocaleHelper.applyLocale(this, tag)
