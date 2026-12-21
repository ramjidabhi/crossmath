package com.glyphgrid.ui

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.glyphgrid.R
import com.glyphgrid.data.PlayerPrefsRepository

object ThemeManager {

    fun applyNightMode(prefs: PlayerPrefsRepository) {
        val target = if (prefs.darkMode) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        if (AppCompatDelegate.getDefaultNightMode() != target) {
            AppCompatDelegate.setDefaultNightMode(target)
        }
    }

    /**
     * Ensures proper status-bar / navigation-bar icon contrast AND edge-to-edge safe insets
     * on Android 15/16/17+ (including display cutouts) across all Activities.
     */
    fun setupEdgeToEdgeAndSystemBars(
        activity: Activity,
        rootView: View,
        prefs: PlayerPrefsRepository
    ) {
        WindowCompat.setDecorFitsSystemWindows(activity.window, false)
        val controller = WindowInsetsControllerCompat(activity.window, activity.window.decorView)
        controller.isAppearanceLightStatusBars = !prefs.darkMode
        controller.isAppearanceLightNavigationBars = !prefs.darkMode

        val baseLeft = rootView.paddingLeft
        val baseTop = rootView.paddingTop
        val baseRight = rootView.paddingRight
        val baseBottom = rootView.paddingBottom

        ViewCompat.setOnApplyWindowInsetsListener(rootView) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(
                baseLeft + bars.left,
                baseTop + bars.top,
                baseRight + bars.right,
                baseBottom + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(rootView)
    }

    fun accentColor(prefs: PlayerPrefsRepository): Int {
        val dark = prefs.darkMode
        return when (prefs.getAccentTheme()) {
            PlayerPrefsRepository.AccentTheme.TEAL_BLUEPRINT ->
                if (dark) Color.parseColor("#6366F1") else Color.parseColor("#4F46E5")
            PlayerPrefsRepository.AccentTheme.AMBER_ATELIER ->
                if (dark) Color.parseColor("#FBBF24") else Color.parseColor("#D97706")
            PlayerPrefsRepository.AccentTheme.INDIGO_INK ->
                if (dark) Color.parseColor("#38BDF8") else Color.parseColor("#0284C7")
            PlayerPrefsRepository.AccentTheme.EMERALD_GRID ->
                if (dark) Color.parseColor("#34D399") else Color.parseColor("#059669")
        }
    }

    fun applyAccentToPrimaryButton(button: Button, prefs: PlayerPrefsRepository) {
        val accent = accentColor(prefs)
        val bg = button.background?.mutate()
        if (bg is GradientDrawable) {
            bg.setColor(accent)
        } else if (prefs.getAccentTheme() != PlayerPrefsRepository.AccentTheme.TEAL_BLUEPRINT) {
            button.backgroundTintList = ColorStateList.valueOf(accent)
        } else {
            button.backgroundTintList = null
        }
        val r = Color.red(accent) / 255.0
        val g = Color.green(accent) / 255.0
        val b = Color.blue(accent) / 255.0
        val luminance = 0.299 * r + 0.587 * g + 0.114 * b
        button.setTextColor(if (luminance > 0.62) Color.parseColor("#0F172A") else Color.WHITE)
    }

    fun fontMultiplier(prefs: PlayerPrefsRepository): Float =
        if (prefs.largeFont) 1.20f else 1.0f

    /**
     * Scales all TextViews in a hierarchy cleanly once when Large Fonts Mode is toggled.
     */
    fun applyLargeFontsIfNeeded(root: View, prefs: PlayerPrefsRepository) {
        if (!prefs.largeFont) return
        val mult = 1.16f
        if (root is TextView) {
            if (root.getTag(R.id.tag_base_text_size) == null) {
                val basePx = root.textSize
                root.setTag(R.id.tag_base_text_size, basePx)
                root.setTextSize(TypedValue.COMPLEX_UNIT_PX, basePx * mult)
            }
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                applyLargeFontsIfNeeded(root.getChildAt(i), prefs)
            }
        }
    }

    fun formatDuration(ms: Long): String {
        val secs = (ms / 1000L).coerceAtLeast(0L)
        val m = secs / 60
        val s = secs % 60
        return "%d:%02d".format(m, s)
    }

    fun readableMechanicTag(tag: String): String = when (tag) {
        "pemdas_precedence" -> "Order of Operations (BODMAS / PEMDAS)"
        "exact_division" -> "Exact Division Equations"
        "bidirectional_conduit" -> "Bidirectional Conduits"
        "chained_nodes" -> "Chained Clue Nodes"
        "cage_deduction" -> "Balance Cages (Latin Grid)"
        "chain_path" -> "Chain Relay Paths"
        "pattern_sigil" -> "Geometric Pattern Sigils"
        else -> "Core Hybrid Mix"
    }
}
