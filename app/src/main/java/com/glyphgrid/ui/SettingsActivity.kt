package com.glyphgrid.ui

import android.Manifest
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.glyphgrid.GlyphGridApp
import com.glyphgrid.R
import com.glyphgrid.data.PlayerPrefsRepository
import com.glyphgrid.databinding.ActivitySettingsBinding
import com.glyphgrid.hooks.DailyReminderScheduler

class SettingsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySettingsBinding
    private lateinit var app: GlyphGridApp
    private var activeDialog: AlertDialog? = null

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            promptReminderTime()
        } else {
            app.prefs.reminderEnabled = false
            binding.swReminder.isChecked = false
            Toast.makeText(
                this,
                "Notification permission is required for daily reminders.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as GlyphGridApp
        ThemeManager.applyNightMode(app.prefs)
        super.onCreate(savedInstanceState)
        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ThemeManager.setupEdgeToEdgeAndSystemBars(this, binding.settingsScrollRoot, app.prefs)
        ThemeManager.applyLargeFontsIfNeeded(binding.root, app.prefs)

        val prefs = app.prefs
        binding.btnBack.setOnClickListener { finish() }

        binding.swDarkMode.isChecked = prefs.darkMode
        binding.swLargeFonts.isChecked = prefs.largeFont
        binding.swPemdasBars.isChecked = prefs.showPemdasBars
        binding.swSound.isChecked = prefs.soundEnabled
        binding.swHaptics.isChecked = prefs.hapticsEnabled
        binding.swReminder.isChecked = prefs.reminderEnabled

        binding.swDarkMode.setOnCheckedChangeListener { _, checked ->
            if (prefs.darkMode != checked) {
                prefs.darkMode = checked
                ThemeManager.applyNightMode(prefs)
            }
        }
        binding.swLargeFonts.setOnCheckedChangeListener { _, checked ->
            prefs.largeFont = checked
            recreate()
        }
        binding.swPemdasBars.setOnCheckedChangeListener { _, checked ->
            prefs.showPemdasBars = checked
        }
        binding.swSound.setOnCheckedChangeListener { _, checked ->
            prefs.soundEnabled = checked
        }
        binding.swHaptics.setOnCheckedChangeListener { _, checked ->
            prefs.hapticsEnabled = checked
        }
        binding.swReminder.setOnCheckedChangeListener { _, checked ->
            if (checked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                    != PackageManager.PERMISSION_GRANTED
                ) {
                    if (!prefs.hasAskedNotificationPermission) {
                        prefs.hasAskedNotificationPermission = true
                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        prefs.reminderEnabled = false
                        binding.swReminder.isChecked = false
                        Toast.makeText(
                            this,
                            getString(R.string.notif_perm_settings_hint),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    prefs.reminderEnabled = true
                    promptReminderTime()
                }
            } else {
                prefs.reminderEnabled = false
                DailyReminderScheduler.cancel(this)
            }
        }

        updateDivButtonText()
        binding.btnDivSymbol.setOnClickListener {
            prefs.divisionSymbol = if (prefs.divisionSymbol == "÷") "/" else "÷"
            updateDivButtonText()
        }

        updateLanguageButtonText()
        binding.btnLanguage.setOnClickListener {
            val nextLang = when (prefs.appLanguage) {
                "en" -> "hi"
                "hi" -> "gu"
                else -> "en"
            }
            prefs.appLanguage = nextLang
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(nextLang))
            updateLanguageButtonText()
        }

        binding.btnResetRow.setOnClickListener {
            confirmResetProgress()
        }

        renderAccentThemes()
    }

    override fun onDestroy() {
        super.onDestroy()
        activeDialog?.dismiss()
        activeDialog = null
    }

    private fun promptReminderTime() {
        val prefs = app.prefs
        val dialog = TimePickerDialog(
            this,
            { _, hourOfDay, minute ->
                prefs.reminderEnabled = true
                prefs.reminderHour = hourOfDay
                prefs.reminderMinute = minute
                DailyReminderScheduler.schedule(this, hourOfDay, minute)
                Toast.makeText(
                    this,
                    "Daily reminder set for %02d:%02d".format(hourOfDay, minute),
                    Toast.LENGTH_SHORT
                ).show()
            },
            prefs.reminderHour,
            prefs.reminderMinute,
            true
        )
        dialog.setOnCancelListener {
            prefs.reminderEnabled = false
            binding.swReminder.isChecked = false
        }
        dialog.show()
    }

    private fun confirmResetProgress() {
        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.reset_progress_title))
            .setMessage(getString(R.string.reset_progress_body))
            .setPositiveButton("Reset Everything") { _, _ ->
                app.db.clearAllProgress()
                app.prefs.resetGameplayProgress()
                renderAccentThemes()
                Toast.makeText(this, "Local progress cleared.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun updateDivButtonText() {
        binding.btnDivSymbol.text = getString(R.string.setting_div_format, app.prefs.divisionSymbol)
    }

    private fun updateLanguageButtonText() {
        binding.btnLanguage.text = when (app.prefs.appLanguage) {
            "hi" -> getString(R.string.setting_language_hi)
            "gu" -> getString(R.string.setting_language_gu)
            else -> getString(R.string.setting_language_en)
        }
    }

    private fun renderAccentThemes() {
        binding.accentThemesContainer.removeAllViews()
        val prefs = app.prefs
        val current = prefs.getAccentTheme()
        val dp = resources.displayMetrics.density

        for (theme in PlayerPrefsRepository.AccentTheme.values()) {
            val unlocked = prefs.isAccentUnlocked(theme)
            val btn = Button(this).apply {
                text = when {
                    theme == current -> "✓ ${theme.label} (Active)"
                    unlocked -> theme.label
                    else -> "🔒 ${theme.label} (Unlocks at ${theme.unlockXp} XP)"
                }
                isAllCaps = false
                isEnabled = unlocked
                alpha = if (unlocked) 1.0f else 0.55f
                background = ContextCompat.getDrawable(
                    context,
                    if (theme == current) R.drawable.bg_btn_primary else R.drawable.bg_btn_outline
                )
                if (theme == current) {
                    ThemeManager.applyAccentToPrimaryButton(this, prefs)
                } else {
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (44 * dp).toInt()
                )
                lp.bottomMargin = (8 * dp).toInt()
                layoutParams = lp
                setOnClickListener {
                    prefs.accentThemeKey = theme.key
                    renderAccentThemes()
                }
            }
            binding.accentThemesContainer.addView(btn)
        }
    }
}
