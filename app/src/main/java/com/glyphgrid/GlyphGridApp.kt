package com.glyphgrid

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.glyphgrid.data.GlyphDbHelper
import com.glyphgrid.data.LevelRepository
import com.glyphgrid.data.PlayerPrefsRepository
import com.glyphgrid.hooks.AnalyticsLogger
import com.glyphgrid.hooks.DefaultMonetizationHooks
import com.glyphgrid.hooks.LocalAnalyticsLogger
import java.util.concurrent.Executors

class GlyphGridApp : Application() {

    lateinit var db: GlyphDbHelper
        private set
    lateinit var prefs: PlayerPrefsRepository
        private set
    lateinit var levels: LevelRepository
        private set
    lateinit var monetization: DefaultMonetizationHooks
        private set
    lateinit var analytics: AnalyticsLogger
        private set

    override fun onCreate() {
        super.onCreate()
        prefs = PlayerPrefsRepository(this)
        db = GlyphDbHelper(this)
        levels = LevelRepository(this)
        monetization = DefaultMonetizationHooks(prefs)
        analytics = LocalAnalyticsLogger()

        // Apply saved language ("en" or "hi")
        val langTag = prefs.appLanguage
        if (langTag.isNotBlank()) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(langTag))
        }

        // Pre-warm levels_index.json off the main thread for instant dashboard rendering
        Executors.newSingleThreadExecutor().execute {
            try {
                levels.getIndex()
            } catch (_: Throwable) {
            }
        }
    }
}
