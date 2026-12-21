package com.glyphgrid.ui

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.glyphgrid.GlyphGridApp
import com.glyphgrid.R
import com.glyphgrid.databinding.ActivityStatsBinding
import com.glyphgrid.engine.PlayMode
import com.glyphgrid.engine.StreakCalculator
import java.util.Calendar

class StatsCalendarActivity : AppCompatActivity() {

    private lateinit var binding: ActivityStatsBinding
    private lateinit var app: GlyphGridApp

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as GlyphGridApp
        ThemeManager.applyNightMode(app.prefs)
        super.onCreate(savedInstanceState)
        binding = ActivityStatsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ThemeManager.setupEdgeToEdgeAndSystemBars(this, binding.statsScrollRoot, app.prefs)
        ThemeManager.applyLargeFontsIfNeeded(binding.root, app.prefs)

        binding.btnBack.setOnClickListener { finish() }
    }

    override fun onResume() {
        super.onResume()
        renderStats()
    }

    private fun renderStats() {
        val prefs = app.prefs
        val stats = app.db.getAggregateStats()
        val todayIso = StreakCalculator.todayLocalIso()
        val dp = resources.displayMetrics.density

        // 1. Highlighted Today's Missions
        val q = prefs.getDailyQuestStatus(todayIso)
        val doneCount = (if (q.warmupClaimed) 1 else 0) +
            (if (q.sharpClaimed) 1 else 0) +
            (if (q.dailyChallengeDoneToday) 1 else 0)
        binding.tvMissionsProgressPill.text = "$doneCount / 3"
        binding.progressMissions.progress = doneCount
        binding.missionsRowsContainer.removeAllViews()

        val missions = listOf(
            Triple(q.warmupClaimed, "Solve ${q.solvedToday.coerceAtMost(3)}/3 puzzles today", "+2 ✦"),
            Triple(q.sharpClaimed, "Clean zero-hint clear (${q.cleanSolvesToday.coerceAtMost(1)}/1)", "+2 ✦"),
            Triple(q.dailyChallengeDoneToday, "Daily Challenge (${if (q.dailyChallengeDoneToday) "1" else "0"}/1)", "+3 ✦")
        )
        for ((done, title, reward) in missions) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundColor(if (done) 0x2634D399 else 0x1AFFFFFF)
                setPadding((10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = (6 * dp).toInt()
                layoutParams = lp
            }
            val tvCheck = TextView(this).apply {
                text = if (done) "✓" else "○"
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(if (done) 0xFF34D399.toInt() else 0xFFCBD5E1.toInt())
            }
            val tvTitle = TextView(this).apply {
                text = title
                textSize = 13f
                setTextColor(Color.WHITE)
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                lp.marginStart = (10 * dp).toInt()
                layoutParams = lp
            }
            val tvReward = TextView(this).apply {
                text = if (done) "Claimed" else reward
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(if (done) 0xFF34D399.toInt() else 0xFFFDE047.toInt())
            }
            row.addView(tvCheck)
            row.addView(tvTitle)
            row.addView(tvReward)
            binding.missionsRowsContainer.addView(row)
        }

        // 2. Stylish Rank Crest & XP Progress
        val nextXp = when {
            prefs.xp < 150 -> 150 to "Pattern Seeker"
            prefs.xp < 500 -> 500 to "Grid Drafter"
            prefs.xp < 1200 -> 1200 to "Conduit Adept"
            prefs.xp < 2200 -> 2200 to "Lattice Master"
            prefs.xp < 4000 -> 4000 to "Grand Architect"
            else -> 4000 to "Max Rank"
        }
        binding.tvRankTitle.text = prefs.getRankTitle()
        binding.tvRankTitle.setTextColor(ThemeManager.accentColor(prefs))
        binding.tvRankXp.text = if (prefs.xp >= 4000) {
            "${prefs.xp} XP • Peak Rank Achieved"
        } else {
            "${prefs.xp} / ${nextXp.first} XP → ${nextXp.second}"
        }
        binding.progressRankXp.max = nextXp.first
        binding.progressRankXp.progress = prefs.xp.coerceAtMost(nextXp.first)

        val fastestStr = if (stats.fastestSolveMs > 0) ThemeManager.formatDuration(stats.fastestSolveMs) else "—"
        binding.tvStatSolved.text = "${stats.solvedCount} (${stats.totalStars} ★)\nSolved"
        binding.tvStatAccuracy.text = "${stats.accuracyPercent}%\nAccuracy"
        binding.tvStatFastest.text = "$fastestStr\nFastest"
        binding.tvStatEndless.text = "${prefs.bestEndlessChain} / ${prefs.bestRushScore}\nMastery / Blitz"

        // 3. Monthly Calendar with Bold Today Highlight
        val cal = Calendar.getInstance()
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val monthPrefix = "%04d-%02d".format(year, month)
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val records = app.db.getDailyMonthRecords(monthPrefix)

        cal.set(Calendar.DAY_OF_MONTH, 1)
        val firstDayOfWeek = cal.get(Calendar.DAY_OF_WEEK)
        val leadingBlanks = (firstDayOfWeek + 5) % 7

        binding.tvStreakSummary.text =
            "🔥 ${prefs.currentStreak}d Streak  •  Best ${prefs.bestStreak}d  •  ❄ ${prefs.streakFreezes} Freeze"

        binding.calendarGrid.removeAllViews()
        val weekdays = arrayOf("M", "T", "W", "T", "F", "S", "S")
        for (wd in weekdays) {
            val h = TextView(this).apply {
                text = wd
                gravity = Gravity.CENTER
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (24 * dp).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                layoutParams = params
            }
            binding.calendarGrid.addView(h)
        }

        repeat(leadingBlanks) {
            val spacer = TextView(this).apply {
                text = ""
                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (38 * dp).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                layoutParams = params
            }
            binding.calendarGrid.addView(spacer)
        }

        for (d in 1..daysInMonth) {
            val iso = "%04d-%02d-%02d".format(year, month, d)
            val rec = records[iso]
            val isToday = (iso == todayIso)
            val cell = TextView(this).apply {
                text = when {
                    rec?.completed == true && rec.usedFreeze -> "${d}❄"
                    rec?.completed == true -> "${d}✓"
                    isToday -> "[$d]"
                    else -> d.toString()
                }
                gravity = Gravity.CENTER
                textSize = if (isToday) 13f else 12f
                if (isToday) setTypeface(null, android.graphics.Typeface.BOLD)

                when {
                    isToday && rec?.completed != true -> {
                        background = ContextCompat.getDrawable(context, R.drawable.bg_btn_primary)
                        setTextColor(Color.WHITE)
                    }
                    rec?.completed == true -> {
                        background = ContextCompat.getDrawable(context, R.drawable.bg_pill)
                        setTextColor(ContextCompat.getColor(context, R.color.state_solved))
                    }
                    else -> {
                        background = ContextCompat.getDrawable(context, R.drawable.bg_btn_outline)
                        setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                    }
                }
                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (38 * dp).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins((2 * dp).toInt(), (2 * dp).toInt(), (2 * dp).toInt(), (2 * dp).toInt())
                }
                layoutParams = params
            }
            binding.calendarGrid.addView(cell)
        }

        // 4. Adaptive Weak-Spot Focus & Zen Practice Launch
        val weakest = app.db.getWeakestMechanicTags(1).firstOrNull()
        val practiceTag = weakest?.first ?: "core_hybrid"
        binding.tvWeakSpotDesc.text = if (weakest != null) {
            "${ThemeManager.readableMechanicTag(weakest.first)} (${weakest.second}×)"
        } else {
            getString(R.string.stats_weak_spots_empty)
        }
        ThemeManager.applyAccentToPrimaryButton(binding.btnPracticeWeak, prefs)
        binding.btnPracticeWeak.setOnClickListener {
            val intent = Intent(this, PuzzleActivity::class.java).apply {
                putExtra(PuzzleActivity.EXTRA_MODE, PlayMode.ZEN_PRACTICE.name)
                putExtra(PuzzleActivity.EXTRA_LEVEL_ID, 1)
                putExtra(PuzzleActivity.EXTRA_PRACTICE_TAG, practiceTag)
            }
            startActivity(intent)
        }
    }
}
