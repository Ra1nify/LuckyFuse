package io.github.ra1nify.luckyfuse

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import io.github.ra1nify.luckyfuse.data.pref.AppLocale
import io.github.ra1nify.luckyfuse.data.pref.UserPreferencesRepository
import io.github.ra1nify.luckyfuse.logging.LuckyLog
import io.github.ra1nify.luckyfuse.ui.MainApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    // Apply mirrored per-app locale on API < 33.
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(io.github.ra1nify.luckyfuse.util.LocaleHelper.wrapForLocale(newBase))
    }

    private val prefsRepository by lazy { UserPreferencesRepository(applicationContext) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MainApp()
        }
    }

    override fun onResume() {
        super.onResume()
        // Sync system per-app language on API 33+.
        if (android.os.Build.VERSION.SDK_INT < 33) return
        // Compare before writing.
        lifecycleScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val lm = getSystemService(android.app.LocaleManager::class.java)
                        ?: return@withContext
                    val sysTags = lm.applicationLocales.toLanguageTags()
                    if (sysTags.isBlank()) return@withContext
                    val matched = AppLocale.fromSystemTag(sysTags) ?: return@withContext
                    if (prefsRepository.appLocale.first() != matched) {
                        prefsRepository.setAppLocale(matched)
                    }
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                LuckyLog.w(TAG, "sync system per-app locale failed", t)
            }
        }
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
