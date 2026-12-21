package com.glyphgrid.hooks

import android.util.Log

/**
 * Privacy-first local analytics hook. Collects zero PII or device tracking IDs by default.
 */
interface AnalyticsLogger {
    fun logEvent(name: String, params: Map<String, Any> = emptyMap())
}

object AnalyticsEvents {
    const val LEVEL_START = "level_start"
    const val LEVEL_COMPLETE = "level_complete"
    const val LEVEL_FAIL = "level_fail"
    const val HINT_USED = "hint_used"
    const val DAILY_COMPLETE = "daily_complete"
    const val STREAK_EXTENDED = "streak_extended"
    const val MODE_SELECTED = "mode_selected"
}

class LocalAnalyticsLogger : AnalyticsLogger {
    override fun logEvent(name: String, params: Map<String, Any>) {
        Log.d("GlyphGridAnalytics", "$name $params")
    }
}
