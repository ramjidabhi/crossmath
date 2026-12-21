package com.glyphgrid.ui

import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.glyphgrid.GlyphGridApp
import com.glyphgrid.R
import com.glyphgrid.data.PlayerPrefsRepository
import com.glyphgrid.databinding.ActivityShopBinding

class ShopActivity : AppCompatActivity() {

    private lateinit var binding: ActivityShopBinding
    private lateinit var app: GlyphGridApp

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as GlyphGridApp
        ThemeManager.applyNightMode(app.prefs)
        super.onCreate(savedInstanceState)
        binding = ActivityShopBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ThemeManager.setupEdgeToEdgeAndSystemBars(this, binding.shopScrollRoot, app.prefs)
        ThemeManager.applyLargeFontsIfNeeded(binding.root, app.prefs)

        binding.btnBack.setOnClickListener { finish() }
        binding.btnWatchAdDiamonds.setOnClickListener {
            RewardedAdDialog.show(
                activity = this,
                app = app,
                onDiamondsGranted = { granted ->
                    Toast.makeText(this, "💎 +$granted Diamonds added!", Toast.LENGTH_SHORT).show()
                    renderShop()
                },
                onUnavailable = {
                    Toast.makeText(this, "Ad preview unavailable right now.", Toast.LENGTH_SHORT).show()
                }
            )
        }
        binding.btnBuyFreeze.setOnClickListener {
            if (app.prefs.buyStreakFreeze(8)) {
                Toast.makeText(this, "❄ Streak Freeze added!", Toast.LENGTH_SHORT).show()
                renderShop()
            } else {
                Toast.makeText(this, "Need 8 💎 Diamonds! Watch an ad or clear Daily Quests.", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        renderShop()
    }

    private fun renderShop() {
        val prefs = app.prefs
        binding.tvShopSparks.text = "💎 ${prefs.sparksBalance}"
        binding.tvFreezeOwned.text = "Owned: ${prefs.streakFreezes}"
        ThemeManager.applyAccentToPrimaryButton(binding.btnBuyFreeze, prefs)

        binding.shopThemesContainer.removeAllViews()
        val dp = resources.displayMetrics.density
        val current = prefs.getAccentTheme()

        for (theme in PlayerPrefsRepository.AccentTheme.values()) {
            val unlocked = prefs.isAccentUnlocked(theme)
            val isActive = (theme == current)
            val cost = (theme.unlockXp / 25).coerceAtLeast(6)

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = ContextCompat.getDrawable(context, R.drawable.bg_card)
                setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
                lp.bottomMargin = (10 * dp).toInt()
                layoutParams = lp
            }

            val icon = ImageView(this).apply {
                setImageResource(R.drawable.ic_palette)
                val lp = LinearLayout.LayoutParams((28 * dp).toInt(), (28 * dp).toInt())
                layoutParams = lp
            }
            val label = TextView(this).apply {
                text = theme.label
                textSize = 15f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                lp.marginStart = (12 * dp).toInt()
                layoutParams = lp
            }
            val actionBtn = Button(this).apply {
                isAllCaps = false
                textSize = 13f
                text = when {
                    isActive -> "✓ Active"
                    unlocked -> "Use"
                    else -> "$cost 💎"
                }
                background = ContextCompat.getDrawable(
                    context,
                    if (isActive) R.drawable.bg_btn_outline else R.drawable.bg_btn_primary
                )
                if (!isActive) {
                    ThemeManager.applyAccentToPrimaryButton(this, prefs)
                } else {
                    setTextColor(ContextCompat.getColor(context, R.color.state_solved))
                }
                val lp = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    (38 * dp).toInt()
                )
                layoutParams = lp
                setOnClickListener {
                    if (unlocked) {
                        prefs.accentThemeKey = theme.key
                        renderShop()
                    } else if (prefs.unlockAccentWithSparks(theme, cost)) {
                        Toast.makeText(this@ShopActivity, "Unlocked ${theme.label}!", Toast.LENGTH_SHORT).show()
                        renderShop()
                    } else {
                        Toast.makeText(this@ShopActivity, "Need $cost 💎 Diamonds (or ${theme.unlockXp} XP)!", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            row.addView(icon)
            row.addView(label)
            row.addView(actionBtn)
            binding.shopThemesContainer.addView(row)
        }
    }
}
