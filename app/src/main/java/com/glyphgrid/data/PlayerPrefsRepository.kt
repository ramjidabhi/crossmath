package com.glyphgrid.data

import android.content.Context
import android.content.SharedPreferences
import com.glyphgrid.engine.StreakCalculator

/**
 * Local preferences & single-currency progression economy ("Insight Sparks").
 * Zero confusing overlapping coins/gems/tickets.
 */
class PlayerPrefsRepository(context: Context) {

    enum class AccentTheme(val key: String, val label: String, val unlockXp: Int) {
        TEAL_BLUEPRINT("teal", "Blueprint Teal", 0),
        AMBER_ATELIER("amber", "Atelier Amber", 150),
        INDIGO_INK("indigo", "Drafting Indigo", 400),
        EMERALD_GRID("emerald", "Matrix Jade", 800)
    }

    private val prefs: SharedPreferences =
        context.getSharedPreferences("glyphgrid_prefs", Context.MODE_PRIVATE)

    var sparksBalance: Int
        get() = prefs.getInt("sparks_balance", 12) // Generous starting balance
        set(value) = prefs.edit().putInt("sparks_balance", value.coerceAtLeast(0)).apply()

    var xp: Int
        get() = prefs.getInt("xp", 0)
        set(value) = prefs.edit().putInt("xp", value.coerceAtLeast(0)).apply()

    var currentStreak: Int
        get() = prefs.getInt("current_streak", 0)
        set(value) = prefs.edit().putInt("current_streak", value.coerceAtLeast(0)).apply()

    var bestStreak: Int
        get() = prefs.getInt("best_streak", 0)
        set(value) = prefs.edit().putInt("best_streak", value.coerceAtLeast(0)).apply()

    var lastCompletedDate: String?
        get() = prefs.getString("last_completed_date", null)
        set(value) = prefs.edit().putString("last_completed_date", value).apply()

    var streakFreezes: Int
        get() = prefs.getInt("streak_freezes", 1) // Start with 1 free Streak Freeze
        set(value) = prefs.edit().putInt("streak_freezes", value.coerceAtLeast(0)).apply()

    var lastActiveLevelId: Int
        get() = prefs.getInt("last_active_level", 1)
        set(value) = prefs.edit().putInt("last_active_level", value.coerceAtLeast(1)).apply()

    var bestEndlessChain: Int
        get() = prefs.getInt("best_endless_chain", 0)
        set(value) = prefs.edit().putInt("best_endless_chain", value.coerceAtLeast(0)).apply()

    var bestRushScore: Int
        get() = prefs.getInt("best_rush_score", 0)
        set(value) = prefs.edit().putInt("best_rush_score", value.coerceAtLeast(0)).apply()

    var darkMode: Boolean
        get() = prefs.getBoolean("dark_mode", true) // Cosmic dark atelier default
        set(value) = prefs.edit().putBoolean("dark_mode", value).apply()

    var largeFont: Boolean
        get() = prefs.getBoolean("large_font", false)
        set(value) = prefs.edit().putBoolean("large_font", value).apply()

    var showPemdasBars: Boolean
        get() = prefs.getBoolean("show_pemdas_bars", true)
        set(value) = prefs.edit().putBoolean("show_pemdas_bars", value).apply()

    var divisionSymbol: String
        get() = prefs.getString("div_symbol", "÷") ?: "÷"
        set(value) = prefs.edit().putString("div_symbol", value).apply()

    var soundEnabled: Boolean
        get() = prefs.getBoolean("sound_enabled", true)
        set(value) = prefs.edit().putBoolean("sound_enabled", value).apply()

    var hapticsEnabled: Boolean
        get() = prefs.getBoolean("haptics_enabled", true)
        set(value) = prefs.edit().putBoolean("haptics_enabled", value).apply()

    var accentThemeKey: String
        get() = prefs.getString("accent_theme", AccentTheme.TEAL_BLUEPRINT.key) ?: AccentTheme.TEAL_BLUEPRINT.key
        set(value) = prefs.edit().putString("accent_theme", value).apply()

    var reminderEnabled: Boolean
        get() = prefs.getBoolean("reminder_enabled", false)
        set(value) = prefs.edit().putBoolean("reminder_enabled", value).apply()

    var reminderHour: Int
        get() = prefs.getInt("reminder_hour", 19)
        set(value) = prefs.edit().putInt("reminder_hour", value).apply()

    var reminderMinute: Int
        get() = prefs.getInt("reminder_minute", 30)
        set(value) = prefs.edit().putInt("reminder_minute", value).apply()

    var adsRemoved: Boolean
        get() = prefs.getBoolean("ads_removed", false)
        set(value) = prefs.edit().putBoolean("ads_removed", value).apply()

    var lastInterstitialShownMs: Long
        get() = prefs.getLong("last_interstitial_ms", 0L)
        set(value) = prefs.edit().putLong("last_interstitial_ms", value).apply()

    var reviewPromptShown: Boolean
        get() = prefs.getBoolean("review_prompt_shown", false)
        set(value) = prefs.edit().putBoolean("review_prompt_shown", value).apply()

    var hasSeenHowToPlay: Boolean
        get() = prefs.getBoolean("has_seen_howto", false)
        set(value) = prefs.edit().putBoolean("has_seen_howto", value).apply()

    var hasAskedNotificationPermission: Boolean
        get() = prefs.getBoolean("has_asked_notif_perm", false)
        set(value) = prefs.edit().putBoolean("has_asked_notif_perm", value).apply()

    var appLanguage: String
        get() = prefs.getString("app_language", "en") ?: "en"
        set(value) = prefs.edit().putString("app_language", value).apply()

    var hasSelectedLanguage: Boolean
        get() = prefs.getBoolean("has_selected_language", false)
        set(value) = prefs.edit().putBoolean("has_selected_language", value).apply()

    fun hasSeenTopicGuide(categoryKey: String): Boolean =
        prefs.getBoolean("topic_guide_$categoryKey", false)

    fun markTopicGuideSeen(categoryKey: String) {
        prefs.edit().putBoolean("topic_guide_$categoryKey", true).apply()
    }

    // Daily Micro-Quests (auto-reset per local YYYY-MM-DD calendar date)
    data class DailyQuestStatus(
        val solvedToday: Int,
        val cleanSolvesToday: Int,
        val dailyChallengeDoneToday: Boolean,
        val warmupClaimed: Boolean,
        val sharpClaimed: Boolean
    )

    private fun ensureQuestDate(todayIso: String) {
        val stored = prefs.getString("quest_date", "")
        if (stored != todayIso) {
            prefs.edit()
                .putString("quest_date", todayIso)
                .putInt("quest_solved_today", 0)
                .putInt("quest_clean_today", 0)
                .putBoolean("quest_daily_done", false)
                .putBoolean("quest_warmup_claimed", false)
                .putBoolean("quest_sharp_claimed", false)
                .apply()
        }
    }

    fun getDailyQuestStatus(todayIso: String = StreakCalculator.todayLocalIso()): DailyQuestStatus {
        ensureQuestDate(todayIso)
        return DailyQuestStatus(
            solvedToday = prefs.getInt("quest_solved_today", 0),
            cleanSolvesToday = prefs.getInt("quest_clean_today", 0),
            dailyChallengeDoneToday = prefs.getBoolean("quest_daily_done", false),
            warmupClaimed = prefs.getBoolean("quest_warmup_claimed", false),
            sharpClaimed = prefs.getBoolean("quest_sharp_claimed", false)
        )
    }

    /**
     * Records a puzzle solve toward Daily Micro-Quests and returns bonus Sparks earned from quests.
     */
    fun recordDailyQuestProgress(
        isCleanSolve: Boolean,
        isDailyChallenge: Boolean,
        todayIso: String = StreakCalculator.todayLocalIso()
    ): Int {
        ensureQuestDate(todayIso)
        val solved = prefs.getInt("quest_solved_today", 0) + 1
        val clean = prefs.getInt("quest_clean_today", 0) + if (isCleanSolve) 1 else 0
        val dailyDone = prefs.getBoolean("quest_daily_done", false) || isDailyChallenge

        var questBonusSparks = 0
        var warmupClaimed = prefs.getBoolean("quest_warmup_claimed", false)
        var sharpClaimed = prefs.getBoolean("quest_sharp_claimed", false)

        if (!warmupClaimed && solved >= 3) {
            warmupClaimed = true
            questBonusSparks += 2
            xp += 40
        }
        if (!sharpClaimed && clean >= 1) {
            sharpClaimed = true
            questBonusSparks += 2
            xp += 50
        }

        prefs.edit()
            .putInt("quest_solved_today", solved)
            .putInt("quest_clean_today", clean)
            .putBoolean("quest_daily_done", dailyDone)
            .putBoolean("quest_warmup_claimed", warmupClaimed)
            .putBoolean("quest_sharp_claimed", sharpClaimed)
            .apply()

        return questBonusSparks
    }

    fun resetGameplayProgress() {
        prefs.edit()
            .putInt("sparks_balance", 12)
            .putInt("xp", 0)
            .putInt("current_streak", 0)
            .putInt("best_streak", 0)
            .remove("last_completed_date")
            .putInt("streak_freezes", 1)
            .putInt("last_active_level", 1)
            .putInt("best_endless_chain", 0)
            .putInt("best_rush_score", 0)
            .putString("accent_theme", AccentTheme.TEAL_BLUEPRINT.key)
            .putBoolean("has_seen_howto", false)
            .remove("topic_guide_CROSS_GRID")
            .remove("topic_guide_PATTERN_SIGIL")
            .remove("topic_guide_CHAIN_PATH")
            .remove("topic_guide_HYBRID_CONDUIT")
            .remove("topic_guide_CAGE_DEDUCTION")
            .apply()
    }

    fun getAccentTheme(): AccentTheme =
        AccentTheme.values().firstOrNull { it.key == accentThemeKey } ?: AccentTheme.TEAL_BLUEPRINT

    fun isAccentUnlocked(theme: AccentTheme): Boolean =
        xp >= theme.unlockXp || prefs.getBoolean("unlocked_theme_${theme.key}", false)

    fun unlockAccentWithSparks(theme: AccentTheme, cost: Int): Boolean {
        if (isAccentUnlocked(theme)) {
            accentThemeKey = theme.key
            return true
        }
        if (sparksBalance < cost) return false
        sparksBalance -= cost
        prefs.edit().putBoolean("unlocked_theme_${theme.key}", true).apply()
        accentThemeKey = theme.key
        return true
    }

    fun getUnlockedThemesCount(): Int = AccentTheme.values().count { isAccentUnlocked(it) }

    fun canClaimDailyChest(todayIso: String = StreakCalculator.todayLocalIso()): Boolean =
        prefs.getString("last_chest_date", "") != todayIso

    fun claimDailyChest(todayIso: String = StreakCalculator.todayLocalIso()): Pair<Int, Boolean> {
        if (!canClaimDailyChest(todayIso)) return 0 to false
        val sparksReward = 3 + (currentStreak % 3)
        val bonusFreeze = (currentStreak > 0 && currentStreak % 5 == 0)
        sparksBalance += sparksReward
        if (bonusFreeze) streakFreezes += 1
        prefs.edit().putString("last_chest_date", todayIso).apply()
        return sparksReward to bonusFreeze
    }

    fun buyStreakFreeze(cost: Int = 8): Boolean {
        if (sparksBalance < cost) return false
        sparksBalance -= cost
        streakFreezes += 1
        return true
    }

    fun getRankTitle(): String = when {
        xp >= 4000 -> "Grand Architect"
        xp >= 2200 -> "Lattice Master"
        xp >= 1200 -> "Conduit Adept"
        xp >= 500 -> "Grid Drafter"
        xp >= 150 -> "Pattern Seeker"
        else -> "Apprentice"
    }

    fun applyDailyStreak(todayIso: String = StreakCalculator.todayLocalIso()): StreakCalculator.StreakResult {
        val res = StreakCalculator.recordDailyCompletion(
            lastCompletedIso = lastCompletedDate,
            currentStreak = currentStreak,
            streakFreezes = streakFreezes,
            todayIso = todayIso
        )
        currentStreak = res.newStreak
        if (res.newStreak > bestStreak) bestStreak = res.newStreak
        streakFreezes = res.freezesRemaining
        lastCompletedDate = res.lastCompletedDate
        return res
    }
}
