package com.glyphgrid.ui

import android.Manifest
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import com.glyphgrid.GlyphGridApp
import com.glyphgrid.R
import com.glyphgrid.databinding.ActivityHomeBinding
import com.glyphgrid.engine.PlayMode
import com.glyphgrid.engine.StreakCalculator
import com.glyphgrid.engine.WorldUnlockRules
import com.glyphgrid.hooks.AnalyticsEvents

class HomeActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHomeBinding
    private lateinit var app: GlyphGridApp
    private var activeDialog: AlertDialog? = null
    private var languageDialog: Dialog? = null
    private var appliedLargeFont = false

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Permission asked once per install; never re-prompt automatically
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as GlyphGridApp
        ThemeManager.applyNightMode(app.prefs)
        super.onCreate(savedInstanceState)
        binding = ActivityHomeBinding.inflate(layoutInflater)
        setContentView(binding.root)
        appliedLargeFont = app.prefs.largeFont
        ThemeManager.setupEdgeToEdgeAndSystemBars(this, binding.homeScrollRoot, app.prefs)
        ThemeManager.applyLargeFontsIfNeeded(binding.root, app.prefs)

        if (!app.prefs.hasSelectedLanguage) {
            showFirstTimeLanguageDialog()
        } else {
            askNotificationPermissionOnceIfNeeded()
        }

        binding.btnHomeHelp.setOnClickListener {
            app.prefs.hasSeenHowToPlay = true
            binding.tvGuideNewBadge.visibility = View.GONE
            showHowToPlayDialog()
        }
        binding.pillSparks.setOnClickListener {
            RewardedAdDialog.show(
                activity = this,
                app = app,
                onDiamondsGranted = { granted ->
                    Toast.makeText(this, "💎 +$granted Diamonds added!", Toast.LENGTH_SHORT).show()
                    refreshDashboard()
                },
                onUnavailable = {
                    startActivity(Intent(this, ShopActivity::class.java))
                }
            )
        }
        binding.btnTopGift.setOnClickListener {
            claimOrOpenGift()
        }
        binding.cardChestReady.setOnClickListener {
            claimOrOpenGift()
        }
        binding.btnResumeLevel.setOnClickListener {
            val idx = app.levels.getIndex()
            val targetId = app.prefs.lastActiveLevelId.coerceAtLeast(1)
            val targetWorld = idx.worlds.firstOrNull { targetId in it.startLevel..it.endLevel }
            if (targetWorld != null) {
                val progress = app.db.getAllProgressMap()
                val starsPerWorld = idx.worlds.associate { w ->
                    w.worldId to (w.startLevel..w.endLevel).sumOf { lid -> progress[lid]?.stars ?: 0 }
                }
                if (!com.glyphgrid.engine.WorldUnlockRules.isWorldUnlocked(targetWorld.worldId, idx.worlds, starsPerWorld)) {
                    val req = com.glyphgrid.engine.WorldUnlockRules.requiredStarsInPrevWorld(targetWorld.worldId, idx.worlds)
                    val cur = starsPerWorld[targetWorld.worldId - 1] ?: 0
                    Toast.makeText(
                        this,
                        "🔒 Earn $req ★ in W${targetWorld.worldId - 1} ($cur/$req ★) to unlock W${targetWorld.worldId}!",
                        Toast.LENGTH_LONG
                    ).show()
                    startActivity(Intent(this, WorldsActivity::class.java))
                    return@setOnClickListener
                }
            }
            launchPuzzle(PlayMode.CAMPAIGN, targetId)
        }
        binding.cardDailyQuest.setOnClickListener {
            launchPuzzle(PlayMode.DAILY, 0)
        }
        binding.cardModeCampaign.setOnClickListener {
            app.analytics.logEvent(AnalyticsEvents.MODE_SELECTED, mapOf("mode" to "campaign"))
            startActivity(Intent(this, WorldsActivity::class.java))
        }
        binding.cardModeEndless.setOnClickListener {
            launchPuzzle(PlayMode.ENDLESS_MASTERY, 1)
        }
        binding.cardModeRush.setOnClickListener {
            launchPuzzle(PlayMode.QUICK_RUSH, 1)
        }
        binding.cardModeZen.setOnClickListener {
            val weakest = app.db.getWeakestMechanicTags(1).firstOrNull()?.first ?: "core_hybrid"
            launchPuzzle(PlayMode.ZEN_PRACTICE, 1, weakest)
        }
        binding.cardShop.setOnClickListener {
            startActivity(Intent(this, ShopActivity::class.java))
        }
        binding.btnStats.setOnClickListener {
            startActivity(Intent(this, StatsCalendarActivity::class.java))
        }
        binding.btnSettings.setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
    }

    override fun onResume() {
        super.onResume()
        if (appliedLargeFont != app.prefs.largeFont) {
            recreate()
            return
        }
        binding.heroEmblemView.startAnimation()
        refreshDashboard()
    }

    private fun askNotificationPermissionOnceIfNeeded() {
        if (app.prefs.hasAskedNotificationPermission) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            app.prefs.hasAskedNotificationPermission = true
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            app.prefs.hasAskedNotificationPermission = true
        }
    }

    override fun onPause() {
        super.onPause()
        binding.heroEmblemView.stopAnimation()
    }

    override fun onDestroy() {
        super.onDestroy()
        activeDialog?.dismiss()
        activeDialog = null
        languageDialog?.dismiss()
        languageDialog = null
    }

    private fun showFirstTimeLanguageDialog() {
        languageDialog?.dismiss()
        val dp = resources.displayMetrics.density
        val dialog = Dialog(this).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(false)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(context, R.drawable.bg_card)
            setPadding((22 * dp).toInt(), (22 * dp).toInt(), (22 * dp).toInt(), (20 * dp).toInt())
        }
        val title = TextView(this).apply {
            text = "Choose Language\nभाषा चुनें • ભાષા પસંદ કરો"
            textSize = 18f
            gravity = Gravity.CENTER
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(context, R.color.text_primary))
            setPadding(0, 0, 0, (14 * dp).toInt())
        }
        root.addView(title)

        val options = listOf(
            "en" to "English",
            "hi" to "हिन्दी (Hindi)",
            "gu" to "ગુજરાતી (Gujarati)"
        )
        for ((code, label) in options) {
            val btn = Button(this).apply {
                text = label
                isAllCaps = false
                textSize = 16f
                setTypeface(null, android.graphics.Typeface.BOLD)
                background = ContextCompat.getDrawable(
                    context,
                    if (code == "en") R.drawable.bg_btn_primary else R.drawable.bg_btn_outline
                )
                if (code == "en") {
                    ThemeManager.applyAccentToPrimaryButton(this, app.prefs)
                } else {
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (50 * dp).toInt()
                )
                lp.bottomMargin = (10 * dp).toInt()
                layoutParams = lp
                setOnClickListener {
                    app.prefs.appLanguage = code
                    app.prefs.hasSelectedLanguage = true
                    dialog.dismiss()
                    AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(code))
                    askNotificationPermissionOnceIfNeeded()
                }
            }
            root.addView(btn)
        }

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (resources.displayMetrics.widthPixels * 0.88).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        languageDialog = dialog
        dialog.show()
    }

    private fun claimOrOpenGift() {
        val todayIso = StreakCalculator.todayLocalIso()
        if (app.prefs.canClaimDailyChest(todayIso)) {
            val (sparks, freeze) = app.prefs.claimDailyChest(todayIso)
            val extra = if (freeze) " + 1 ❄ Freeze!" else ""
            Toast.makeText(this, "🎁 +$sparks ✦ Sparks$extra", Toast.LENGTH_SHORT).show()
            refreshDashboard()
        } else {
            startActivity(Intent(this, ShopActivity::class.java))
        }
    }

    private fun refreshDashboard() {
        val prefs = app.prefs
        val index = app.levels.getIndex()
        val progress = app.db.getAllProgressMap()
        val stats = app.db.getAggregateStats()
        val resumeId = prefs.lastActiveLevelId.coerceAtLeast(1)
        val todayIso = StreakCalculator.todayLocalIso()

        binding.heroEmblemView.setAccentColor(ThemeManager.accentColor(prefs))
        binding.tvSparksPill.text = prefs.sparksBalance.toString()
        binding.tvGuideNewBadge.visibility = if (prefs.hasSeenHowToPlay) View.GONE else View.VISIBLE

        val chestReady = prefs.canClaimDailyChest(todayIso)
        binding.tvGiftFreeBadge.visibility = if (chestReady) View.VISIBLE else View.GONE
        binding.cardChestReady.visibility = if (chestReady) View.VISIBLE else View.GONE

        val worldsCleared = index.worlds.count { w ->
            (w.startLevel..w.endLevel).all { lid ->
                progress[lid]?.completed == true
            }
        }
        binding.tvHeroSubtitle.text = getString(R.string.home_hero_subtitle, worldsCleared, stats.totalStars)

        val dailyDone = app.db.isDailyCompleted(todayIso)
        binding.tvDailyStatus.text = if (dailyDone) getString(R.string.home_daily_done) else getString(R.string.home_daily_ready)
        binding.tvStreakTopPill.text = "🔥 ${prefs.currentStreak}"
        val filledDots = (prefs.currentStreak % 5).let { if (prefs.currentStreak > 0 && it == 0) 5 else it }
        binding.tvStreakDots.text = "●".repeat(filledDots) + "○".repeat(5 - filledDots)

        val starsPerWorld = index.worlds.associate { w ->
            w.worldId to (w.startLevel..w.endLevel).sumOf { lid -> progress[lid]?.stars ?: 0 }
        }
        val targetWorld = index.worlds.firstOrNull { resumeId in it.startLevel..it.endLevel }
        val isTargetLocked = targetWorld != null &&
            !WorldUnlockRules.isWorldUnlocked(targetWorld.worldId, index.worlds, starsPerWorld)

        binding.btnResumeLevel.text = if (isTargetLocked) {
            getString(R.string.home_world_locked_cta, targetWorld!!.worldId)
        } else {
            getString(R.string.home_play_level_cta, resumeId)
        }
        val weakestTag = app.db.getWeakestMechanicTags(1).firstOrNull()?.first
        binding.tvZenSub.text = if (weakestTag != null) {
            ThemeManager.readableMechanicTag(weakestTag)
        } else {
            getString(R.string.mode_zen_desc)
        }
        binding.tvEndlessSub.text = "Best ${prefs.bestEndlessChain}"
        binding.tvRushSub.text = "Best ${prefs.bestRushScore}"
        binding.tvLevelsSub.text = "${stats.solvedCount}/${index.totalLevels}"
        binding.tvShopSub.text = "${prefs.getUnlockedThemesCount()}/4"

        val q = prefs.getDailyQuestStatus(todayIso)
        val doneMissions = (if (q.warmupClaimed) 1 else 0) +
            (if (q.sharpClaimed) 1 else 0) +
            (if (q.dailyChallengeDoneToday) 1 else 0)
        binding.tvMissionsSub.text = "$doneMissions/3"
        binding.dotMissionsAlert.visibility = if (doneMissions < 3) View.VISIBLE else View.GONE
    }

    private fun showHowToPlayDialog() {
        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this)
            .setTitle("5 Puzzle Symbols")
            .setMessage(
                "⊞  Cross Grid — Fill tiles using PEMDAS (×/÷ before +/−)\n" +
                    "△  Pattern Sigil — Spot the rule from 2 shapes, solve ?\n" +
                    "▦  Balance Cages — Digits 1–N once per row/col matching cage\n" +
                    "⊶  Chain Relay — Connect Start to Target step-by-step\n" +
                    "◈  Conduit Hybrid — Clue Node unlocks ◈ on the grid!"
            )
            .setPositiveButton(getString(R.string.howto_got_it), null)
            .show()
    }

    private fun launchPuzzle(mode: PlayMode, levelOrStage: Int, practiceTag: String? = null) {
        app.analytics.logEvent(AnalyticsEvents.MODE_SELECTED, mapOf("mode" to mode.name))
        val intent = Intent(this, PuzzleActivity::class.java).apply {
            putExtra(PuzzleActivity.EXTRA_MODE, mode.name)
            putExtra(PuzzleActivity.EXTRA_LEVEL_ID, levelOrStage)
            if (practiceTag != null) {
                putExtra(PuzzleActivity.EXTRA_PRACTICE_TAG, practiceTag)
            }
        }
        startActivity(intent)
    }
}
