package com.glyphgrid.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.glyphgrid.GlyphGridApp
import com.glyphgrid.R
import com.glyphgrid.databinding.ActivityWorldsBinding
import com.glyphgrid.engine.PlayMode
import com.glyphgrid.engine.PuzzleCategory
import com.glyphgrid.engine.WorldSummary
import com.glyphgrid.engine.WorldUnlockRules

class WorldsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWorldsBinding
    private lateinit var app: GlyphGridApp
    private var selectedWorld: WorldSummary? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as GlyphGridApp
        ThemeManager.applyNightMode(app.prefs)
        super.onCreate(savedInstanceState)
        binding = ActivityWorldsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ThemeManager.setupEdgeToEdgeAndSystemBars(this, binding.worldsRoot, app.prefs)
        ThemeManager.applyLargeFontsIfNeeded(binding.root, app.prefs)

        val savedWorldId = savedInstanceState?.getInt("selected_world_id", -1) ?: -1
        if (savedWorldId > 0) {
            selectedWorld = app.levels.getIndex().worlds.firstOrNull { it.worldId == savedWorldId }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (selectedWorld != null) {
                    selectedWorld = null
                    renderWorlds()
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })

        binding.btnBack.setOnClickListener {
            if (selectedWorld != null) {
                selectedWorld = null
                renderWorlds()
            } else {
                finish()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        selectedWorld?.let { outState.putInt("selected_world_id", it.worldId) }
    }

    override fun onResume() {
        super.onResume()
        val w = selectedWorld
        if (w != null) renderLevelsForWorld(w) else renderWorlds()
    }

    private fun categoryIcon(cat: PuzzleCategory?): String = when (cat) {
        PuzzleCategory.CROSS_GRID -> "⊞"
        PuzzleCategory.PATTERN_SIGIL -> "△"
        PuzzleCategory.CAGE_DEDUCTION -> "▦"
        PuzzleCategory.CHAIN_PATH -> "⊶"
        PuzzleCategory.HYBRID_CONDUIT -> "◈"
        null -> "✦"
    }

    private fun renderWorlds() {
        binding.tvWorldsTitle.text = "Worlds"
        binding.worldsContainer.removeAllViews()
        val idx = app.levels.getIndex()
        val progress = app.db.getAllProgressMap()
        val dp = resources.displayMetrics.density
        val activeId = app.prefs.lastActiveLevelId.coerceAtLeast(1)

        // Compute earned stars per world for star-gated progression
        val starsPerWorld = HashMap<Int, Int>()
        val clearedPerWorld = HashMap<Int, Int>()
        for (w in idx.worlds) {
            var stars = 0
            var cleared = 0
            for (lid in w.startLevel..w.endLevel) {
                val lp = progress[lid]
                if (lp?.completed == true) cleared++
                stars += lp?.stars ?: 0
            }
            starsPerWorld[w.worldId] = stars
            clearedPerWorld[w.worldId] = cleared
        }

        for (w in idx.worlds) {
            val cleared = clearedPerWorld[w.worldId] ?: 0
            val stars = starsPerWorld[w.worldId] ?: 0
            val totalInWorld = w.endLevel - w.startLevel + 1
            val unlocked = WorldUnlockRules.isWorldUnlocked(w.worldId, idx.worlds, starsPerWorld)
            val reqPrevStars = WorldUnlockRules.requiredStarsInPrevWorld(w.worldId, idx.worlds)
            val prevStars = starsPerWorld[w.worldId - 1] ?: 0
            val isCurrentWorld = unlocked && activeId in w.startLevel..w.endLevel

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                alpha = if (unlocked) 1.0f else 0.72f
                background = ContextCompat.getDrawable(
                    context,
                    when {
                        isCurrentWorld -> R.drawable.bg_daily_cosmic
                        unlocked -> R.drawable.bg_card
                        else -> R.drawable.bg_dock_tile
                    }
                )
                setPadding((16 * dp).toInt(), (14 * dp).toInt(), (16 * dp).toInt(), (14 * dp).toInt())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = (10 * dp).toInt()
                layoutParams = lp
                setOnClickListener {
                    if (unlocked) {
                        selectedWorld = w
                        renderLevelsForWorld(w)
                    } else {
                        Toast.makeText(
                            this@WorldsActivity,
                            "🔒 Earn $reqPrevStars ★ in W${w.worldId - 1} ($prevStars/$reqPrevStars ★) to unlock W${w.worldId}!",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }

            val topRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val iconView = if (unlocked) {
                ImageView(this).apply {
                    setImageResource(R.drawable.ic_world_crest)
                    layoutParams = LinearLayout.LayoutParams((32 * dp).toInt(), (32 * dp).toInt())
                }
            } else {
                TextView(this).apply {
                    text = "🔒"
                    textSize = 18f
                    gravity = Gravity.CENTER
                    layoutParams = LinearLayout.LayoutParams((32 * dp).toInt(), (32 * dp).toInt())
                }
            }

            val titleCol = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                lp.marginStart = (10 * dp).toInt()
                layoutParams = lp
            }
            val title = TextView(this).apply {
                text = "W${w.worldId} • ${w.name}"
                textSize = 15f * ThemeManager.fontMultiplier(app.prefs)
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(
                    if (isCurrentWorld) 0xFFFFFFFF.toInt()
                    else ContextCompat.getColor(context, R.color.text_primary)
                )
            }
            val sub = TextView(this).apply {
                text = if (unlocked) {
                    "$cleared/$totalInWorld • ${w.startLevel}–${w.endLevel}"
                } else {
                    "Need $reqPrevStars ★ in W${w.worldId - 1} ($prevStars/$reqPrevStars)"
                }
                textSize = 11f
                setTextColor(
                    if (isCurrentWorld) 0xFFCBD5E1.toInt()
                    else ContextCompat.getColor(context, R.color.text_secondary)
                )
            }
            titleCol.addView(title)
            titleCol.addView(sub)

            val metrics = TextView(this).apply {
                text = if (unlocked) "★ $stars/${totalInWorld * 3}" else "LOCKED"
                textSize = 12f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(
                    if (unlocked) ContextCompat.getColor(context, R.color.accent_amber)
                    else ContextCompat.getColor(context, R.color.text_secondary)
                )
            }

            topRow.addView(iconView)
            topRow.addView(titleCol)
            topRow.addView(metrics)

            val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = if (unlocked) totalInWorld else reqPrevStars.coerceAtLeast(1)
                this.progress = if (unlocked) cleared else prevStars.coerceAtMost(reqPrevStars)
                val barLp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    (5 * dp).toInt()
                )
                barLp.topMargin = (9 * dp).toInt()
                layoutParams = barLp
            }
            card.addView(topRow)
            card.addView(bar)
            binding.worldsContainer.addView(card)
        }
    }

    private fun renderLevelsForWorld(world: WorldSummary) {
        binding.tvWorldsTitle.text = "W${world.worldId} • ${world.name}"
        binding.worldsContainer.removeAllViews()
        val progress = app.db.getAllProgressMap()
        val indexMap = app.levels.getIndex().levels.associateBy { it.levelId }
        val dp = resources.displayMetrics.density
        val maxUnlocked = app.prefs.lastActiveLevelId.coerceAtLeast(1)

        val jumpTarget = maxUnlocked.coerceIn(world.startLevel, world.endLevel)
        val jumpBtn = Button(this).apply {
            text = "▶  Lv $jumpTarget"
            isAllCaps = false
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            background = ContextCompat.getDrawable(context, R.drawable.bg_btn_primary)
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (46 * dp).toInt()
            )
            lp.bottomMargin = (10 * dp).toInt()
            layoutParams = lp
            ThemeManager.applyAccentToPrimaryButton(this, app.prefs)
            setOnClickListener { openLevel(jumpTarget) }
        }
        binding.worldsContainer.addView(jumpBtn)

        val grid = GridLayout(this).apply {
            columnCount = 5
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        for (lid in world.startLevel..world.endLevel) {
            val lp = progress[lid]
            val cat = indexMap[lid]?.category
            val isBoss = (lid % 25 == 0)
            val hasSaved = lp?.activeState != null && !lp.completed
            val unlocked = lid <= maxUnlocked || lp?.completed == true

            val btn = Button(this).apply {
                val subMark = when {
                    lp?.completed == true -> "\n" + "★".repeat(lp.stars)
                    hasSaved -> "\n▶"
                    isBoss -> "\n👑"
                    else -> "\n${categoryIcon(cat)}"
                }
                text = "$lid$subMark"
                isAllCaps = false
                textSize = 12f
                gravity = Gravity.CENTER
                isEnabled = unlocked
                alpha = if (unlocked) 1.0f else 0.40f
                background = ContextCompat.getDrawable(
                    context,
                    if (lp?.completed == true || lid == maxUnlocked) R.drawable.bg_btn_outline else R.drawable.bg_card
                )
                setTextColor(
                    when {
                        isBoss -> ContextCompat.getColor(context, R.color.accent_amber)
                        lid == maxUnlocked -> ThemeManager.accentColor(app.prefs)
                        else -> ContextCompat.getColor(context, R.color.text_primary)
                    }
                )
                val params = GridLayout.LayoutParams().apply {
                    width = 0
                    height = (58 * dp).toInt()
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins((3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt(), (3 * dp).toInt())
                }
                layoutParams = params
                setOnClickListener { openLevel(lid) }
            }
            grid.addView(btn)
        }
        binding.worldsContainer.addView(grid)
    }

    private fun openLevel(levelId: Int) {
        val intent = Intent(this, PuzzleActivity::class.java).apply {
            putExtra(PuzzleActivity.EXTRA_MODE, PlayMode.CAMPAIGN.name)
            putExtra(PuzzleActivity.EXTRA_LEVEL_ID, levelId)
        }
        startActivity(intent)
    }
}
