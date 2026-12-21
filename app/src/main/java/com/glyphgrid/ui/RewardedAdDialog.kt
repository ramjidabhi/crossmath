package com.glyphgrid.ui

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.glyphgrid.GlyphGridApp
import com.glyphgrid.R

/**
 * Interactive Rewarded Ad preview dialog wired through RewardedHintProvider.
 * Grants +5 Diamonds (💎) upon completion; ready to swap with a live AdMob SDK adapter.
 */
object RewardedAdDialog {

    fun show(
        activity: Activity,
        app: GlyphGridApp,
        onDiamondsGranted: (Int) -> Unit,
        onUnavailable: (() -> Unit)? = null
    ): Dialog? {
        if (activity.isFinishing || activity.isDestroyed) return null
        if (!app.monetization.isRewardAvailable()) {
            onUnavailable?.invoke()
            return null
        }

        val dp = activity.resources.displayMetrics.density
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCancelable(true)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(activity, R.drawable.bg_card)
            setPadding((20 * dp).toInt(), (20 * dp).toInt(), (20 * dp).toInt(), (18 * dp).toInt())
        }

        val banner = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ContextCompat.getDrawable(activity, R.drawable.bg_daily_cosmic)
            setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (12 * dp).toInt())
        }
        val gemBadge = TextView(activity).apply {
            text = "💎 +5"
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = ContextCompat.getDrawable(activity, R.drawable.bg_pill)
            setPadding((12 * dp).toInt(), (6 * dp).toInt(), (12 * dp).toInt(), (6 * dp).toInt())
        }
        val titleCol = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val lp = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            lp.marginStart = (12 * dp).toInt()
            layoutParams = lp
        }
        val tvHeader = TextView(activity).apply {
            text = "Sponsored Reward"
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
        }
        val tvSub = TextView(activity).apply {
            text = "Watch short preview to earn +5 💎 Diamonds"
            textSize = 12f
            setTextColor(Color.parseColor("#E2E8F0"))
        }
        titleCol.addView(tvHeader)
        titleCol.addView(tvSub)
        banner.addView(gemBadge)
        banner.addView(titleCol)
        root.addView(banner)

        val tvStatus = TextView(activity).apply {
            text = "Reward ready in 3s..."
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            gravity = Gravity.CENTER
            setPadding(0, (16 * dp).toInt(), 0, (8 * dp).toInt())
        }
        root.addView(tvStatus)

        val progressBar = ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 30
            progress = 0
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                (10 * dp).toInt()
            )
            lp.bottomMargin = (16 * dp).toInt()
            layoutParams = lp
        }
        root.addView(progressBar)

        val btnRow = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        val btnCancel = Button(activity).apply {
            text = "Cancel"
            isAllCaps = false
            textSize = 13f
            background = ContextCompat.getDrawable(activity, R.drawable.bg_btn_outline)
            setTextColor(ContextCompat.getColor(activity, R.color.text_primary))
            val lp = LinearLayout.LayoutParams(0, (44 * dp).toInt(), 1f)
            lp.marginEnd = (8 * dp).toInt()
            layoutParams = lp
            setOnClickListener { dialog.dismiss() }
        }
        val btnClaim = Button(activity).apply {
            text = "Watching (3s)..."
            isAllCaps = false
            isEnabled = false
            alpha = 0.55f
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            background = ContextCompat.getDrawable(activity, R.drawable.bg_gold_cta)
            setTextColor(Color.parseColor("#0F172A"))
            val lp = LinearLayout.LayoutParams(0, (44 * dp).toInt(), 1.4f)
            layoutParams = lp
        }
        btnRow.addView(btnCancel)
        btnRow.addView(btnClaim)
        root.addView(btnRow)

        dialog.setContentView(root)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(
                (activity.resources.displayMetrics.widthPixels * 0.90).toInt(),
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val handler = Handler(Looper.getMainLooper())
        var ticks = 0
        val ticker = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                ticks++
                progressBar.progress = ticks.coerceAtMost(30)
                val secLeft = ((30 - ticks) + 9) / 10
                if (ticks >= 30) {
                    tvStatus.text = "🎉 Reward Unlocked! Tap Claim below."
                    btnClaim.text = "Claim +5 💎"
                    btnClaim.isEnabled = true
                    btnClaim.alpha = 1.0f
                } else {
                    tvStatus.text = "Reward ready in ${secLeft}s..."
                    btnClaim.text = "Watching (${secLeft}s)..."
                    handler.postDelayed(this, 100L)
                }
            }
        }

        btnClaim.setOnClickListener {
            if (!btnClaim.isEnabled) return@setOnClickListener
            app.monetization.showRewardedHint(
                onRewardEarned = { granted ->
                    app.prefs.sparksBalance += granted
                    dialog.dismiss()
                    onDiamondsGranted(granted)
                },
                onUnavailable = {
                    dialog.dismiss()
                    onUnavailable?.invoke()
                }
            )
        }

        dialog.setOnDismissListener { handler.removeCallbacksAndMessages(null) }
        dialog.show()
        handler.postDelayed(ticker, 100L)
        return dialog
    }
}
