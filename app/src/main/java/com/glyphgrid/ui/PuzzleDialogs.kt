package com.glyphgrid.ui

import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.glyphgrid.GlyphGridApp
import com.glyphgrid.R
import com.glyphgrid.databinding.DialogHintPageBinding
import com.glyphgrid.databinding.DialogLevelPassedBinding
import com.glyphgrid.databinding.DialogTopicGuideBinding
import com.glyphgrid.engine.HybridPuzzleEngine
import com.glyphgrid.engine.PlayMode
import com.glyphgrid.engine.ProgressiveHint
import com.glyphgrid.engine.PuzzleCategory
import com.glyphgrid.engine.SmartHintEngine
import com.glyphgrid.hooks.AnalyticsEvents

/**
 * Extracted dialog builders for PuzzleActivity (topic guide, 4-step progressive hint, win summary, offline sparks info).
 */
object PuzzleDialogs {

    private fun createStyledDialog(
        activity: AppCompatActivity,
        rootView: View,
        cancelable: Boolean = true
    ): Dialog {
        return Dialog(activity).apply {
            requestWindowFeature(Window.FEATURE_NO_TITLE)
            setCancelable(cancelable)
            setContentView(rootView)
            window?.apply {
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                setLayout(
                    (activity.resources.displayMetrics.widthPixels * 0.94).toInt(),
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
        }
    }

    fun showTopicGuideDialog(
        activity: AppCompatActivity,
        app: GlyphGridApp,
        feedback: SoundHapticFeedback,
        engine: HybridPuzzleEngine,
        autoShown: Boolean,
        onDismissed: () -> Unit
    ): Dialog {
        val cat = engine.puzzle.category
        val gb = DialogTopicGuideBinding.inflate(activity.layoutInflater)
        val guideDialog = createStyledDialog(activity, gb.root)

        gb.tvGuideBadge.text = if (autoShown) "FIRST-TIME TOPIC GUIDE" else "HOW TO PASS • METHOD GUIDE"
        gb.tvGuideTitle.text = "How to Pass: ${cat.displayName}"

        when (cat) {
            PuzzleCategory.CROSS_GRID -> {
                gb.tvGuideIcon.text = "✚"
                gb.tvGuideStep1.text = "Start with a row or column that has only ONE missing '?' cell."
                gb.tvGuideStep2.text = "Tap any '?' box, then pick the matching number tile from the Tray below."
                gb.tvGuideStep3.text = "Compute × and ÷ BEFORE + and − (BODMAS / PEMDAS, shown with amber bars) until every equation balances."
                gb.tvGuideTip.text = "💡 Tip: Tap a filled cell again anytime to return its tile to the tray."
            }
            PuzzleCategory.PATTERN_SIGIL -> {
                gb.tvGuideIcon.text = "▲"
                gb.tvGuideStep1.text = "Inspect Example 1 and Example 2 on the left to find how outer numbers make the center."
                gb.tvGuideStep2.text = "Apply that same formula to the outer numbers of the '?' shape on the right."
                gb.tvGuideStep3.text = "Enter your answer using the number keypad and tap Check ✓ to pass!"
                gb.tvGuideTip.text = "💡 Example: If Top=2, Left=6, Right=9 gives 17, the rule is 2 + 6 + 9 = 17."
            }
            PuzzleCategory.CHAIN_PATH -> {
                gb.tvGuideIcon.text = "⛓"
                gb.tvGuideStep1.text = "Begin from the top START badge and follow each arithmetic arrow downward."
                gb.tvGuideStep2.text = "Tap any '?' step and place a tray tile — the running total updates live on the right."
                gb.tvGuideStep3.text = "Choose the right tile sequence so the final step lands exactly on TARGET."
                gb.tvGuideTip.text = "💡 Tip: For ÷ steps, only numbers that divide evenly can work!"
            }
            PuzzleCategory.HYBRID_CONDUIT -> {
                gb.tvGuideIcon.text = "◈"
                gb.tvGuideStep1.text = "Solve the Cross Equations grid at the bottom first using tiles from the Tray."
                gb.tvGuideStep2.text = "The solved '↗' grid cell sends its value into the Clue Node's '◈' input slot."
                gb.tvGuideStep3.text = "Once all inputs appear in the Clue Node, apply its example rule, type the answer, and tap Check ✓!"
                gb.tvGuideTip.text = "💡 Tip: Every number is solved by you — nothing auto-solves another answer!"
            }
            PuzzleCategory.CAGE_DEDUCTION -> {
                val n = engine.puzzle.cagePuzzle?.size ?: 3
                gb.tvGuideIcon.text = "⊞"
                gb.tvGuideStep1.text = "Place digits 1–$n so NO digit repeats in any row or column (just like mini Sudoku)."
                gb.tvGuideStep2.text = "Each bold border is a Cage with a target (like 6× or 4+). Always fill single '=1' cages first!"
                gb.tvGuideStep3.text = "Tap a square and choose a digit from 1–$n below until every row, column, and cage matches."
                gb.tvGuideTip.text = "💡 Tip: In a 3×3 grid, each row and column contains exactly 1, 2, and 3 once."
            }
        }

        gb.btnGuideStart.setOnClickListener {
            feedback.tap(it)
            app.prefs.markTopicGuideSeen(cat.name)
            guideDialog.dismiss()
        }
        guideDialog.setOnDismissListener {
            app.prefs.markTopicGuideSeen(cat.name)
            onDismissed()
        }

        guideDialog.show()
        return guideDialog
    }

    fun showProgressiveHintDialog(
        activity: AppCompatActivity,
        app: GlyphGridApp,
        feedback: SoundHapticFeedback,
        engine: HybridPuzzleEngine,
        playMode: PlayMode,
        onHighlightChanged: (ProgressiveHint) -> Unit,
        onSparksHudSync: () -> Unit,
        onLogWeakMechanic: () -> Unit,
        onFillNodeAnswer: (nodeId: String, value: Int) -> Unit,
        onApplyBoardHint: (ProgressiveHint) -> Unit,
        onPuzzleSolved: () -> Unit
    ): Dialog {
        val hint: ProgressiveHint = SmartHintEngine.generateHint(engine, app.prefs.divisionSymbol)
        onHighlightChanged(hint)

        var unlockedTier = 1
        val hb = DialogHintPageBinding.inflate(activity.layoutInflater)
        val dialog = createStyledDialog(activity, hb.root)

        hb.tvHintTargetLabel.text = hint.targetLabel
        hb.tvStep1Body.text = hint.step1Nudge
        hb.tvStep2Body.text = hint.step2Guided
        hb.tvStep3Body.text = hint.step3Walkthrough
        hb.tvStep4Body.text = hint.step4AutoFillNote
        hb.tvStep4ValuePill.text = if (hint.suggestedValue != null) "= ${hint.suggestedValue}" else "✓"

        fun styleChip(chip: TextView, stepNum: Int) {
            val active = unlockedTier >= stepNum
            chip.background = ContextCompat.getDrawable(
                activity,
                if (active) R.drawable.bg_btn_primary else R.drawable.bg_btn_outline
            )
            chip.setTextColor(
                ContextCompat.getColor(
                    activity,
                    if (active) R.color.on_accent else R.color.text_secondary
                )
            )
        }

        fun syncHintPage() {
            hb.tvHintSparksBadge.text = "💎 ${app.prefs.sparksBalance}"
            onSparksHudSync()

            styleChip(hb.chipStep1, 1)
            styleChip(hb.chipStep2, 2)
            styleChip(hb.chipStep3, 3)
            styleChip(hb.chipStep4, 4)

            hb.cardStep2.visibility = if (unlockedTier >= 2) View.VISIBLE else View.GONE
            hb.cardStep3.visibility = if (unlockedTier >= 3) View.VISIBLE else View.GONE
            hb.cardStep4.visibility = if (unlockedTier >= 4) View.VISIBLE else View.GONE

            hb.btnHintNextStep.text = when (unlockedTier) {
                1 -> "Unlock Step 2: Pattern / Rule  (1 💎)"
                2 -> "Unlock Step 3: Full Calculation  (1 💎)"
                3 -> "Step 4: Auto-Fill Answer  (1 💎)"
                else -> if (hint.highlightNodeId != null &&
                    (hint.targetLabel.startsWith("Clue Node") || hint.targetLabel == "Pattern Sigil")
                ) {
                    "Tap Check ✓ Below"
                } else {
                    "Done • Continue"
                }
            }
        }
        syncHintPage()

        fun spendSparkOrOfferReward(onGranted: () -> Unit) {
            if (app.prefs.sparksBalance > 0) {
                app.prefs.sparksBalance -= 1
                onSparksHudSync()
                onGranted()
                return
            }
            RewardedAdDialog.show(
                activity = activity,
                app = app,
                onDiamondsGranted = { granted ->
                    syncHintPage()
                    Toast.makeText(activity, "💎 +$granted Diamonds! Tap again to unlock.", Toast.LENGTH_SHORT).show()
                },
                onUnavailable = { showEarnSparksOfflineInfo(activity) }
            )
        }

        hb.btnHintClose.setOnClickListener {
            dialog.dismiss()
            if (unlockedTier >= 4 && engine.isSolved && playMode != PlayMode.ENDLESS_MASTERY) {
                onPuzzleSolved()
            }
        }

        hb.btnHintWatchAd.setOnClickListener {
            feedback.tap(it)
            RewardedAdDialog.show(
                activity = activity,
                app = app,
                onDiamondsGranted = { granted ->
                    syncHintPage()
                    Toast.makeText(activity, "💎 +$granted Diamonds added!", Toast.LENGTH_SHORT).show()
                },
                onUnavailable = { showEarnSparksOfflineInfo(activity) }
            )
        }

        hb.btnHintNextStep.setOnClickListener {
            feedback.tap(it)
            when (unlockedTier) {
                1 -> spendSparkOrOfferReward {
                    unlockedTier = 2
                    engine.recordHintUsed()
                    onLogWeakMechanic()
                    app.analytics.logEvent(AnalyticsEvents.HINT_USED, mapOf("tier" to 2, "level" to engine.puzzle.levelId))
                    syncHintPage()
                }
                2 -> spendSparkOrOfferReward {
                    unlockedTier = 3
                    engine.recordHintUsed()
                    onLogWeakMechanic()
                    app.analytics.logEvent(AnalyticsEvents.HINT_USED, mapOf("tier" to 3, "level" to engine.puzzle.levelId))
                    syncHintPage()
                }
                3 -> spendSparkOrOfferReward {
                    unlockedTier = 4
                    val ans = hint.suggestedValue
                    if (ans != null) {
                        val nodeId = hint.highlightNodeId
                        if (nodeId != null &&
                            (hint.targetLabel.startsWith("Clue Node") || hint.targetLabel == "Pattern Sigil")
                        ) {
                            onFillNodeAnswer(nodeId, ans)
                        } else {
                            onApplyBoardHint(hint)
                        }
                    }
                    engine.recordHintUsed()
                    onLogWeakMechanic()
                    app.analytics.logEvent(AnalyticsEvents.HINT_USED, mapOf("tier" to 4, "level" to engine.puzzle.levelId))
                    syncHintPage()
                }
                else -> {
                    dialog.dismiss()
                    if (engine.isSolved && playMode != PlayMode.ENDLESS_MASTERY) {
                        onPuzzleSolved()
                    }
                }
            }
        }

        dialog.show()
        return dialog
    }

    fun showEarnSparksOfflineInfo(activity: AppCompatActivity) {
        AlertDialog.Builder(activity)
            .setTitle("Need More Sparks?")
            .setMessage(
                "Earn free Sparks anytime offline:\n" +
                    "• Complete Daily Micro-Quests (+2 💎 each)\n" +
                    "• Complete today's Daily Challenge (+3 💎)\n" +
                    "• Clear any Boss milestone every 25 levels (+2 💎)\n" +
                    "• Clear every 10th Campaign level (+1 💎)"
            )
            .setPositiveButton("OK", null)
            .show()
    }

    fun showLevelPassedDialog(
        activity: AppCompatActivity,
        app: GlyphGridApp,
        feedback: SoundHapticFeedback,
        engine: HybridPuzzleEngine,
        playMode: PlayMode,
        currentLevelId: Int,
        elapsedMs: Long,
        stars: Int,
        xpGain: Int,
        bonusSparks: Int,
        cleanSolve: Boolean,
        title: String,
        worldProgressNote: String,
        shareSummary: String,
        onSparksHudSync: () -> Unit,
        onNextClicked: () -> Unit,
        onRestartClicked: () -> Unit,
        onHomeClicked: () -> Unit
    ): Dialog {
        val wb = DialogLevelPassedBinding.inflate(activity.layoutInflater)
        val winDialog = createStyledDialog(activity, wb.root, cancelable = false)

        wb.tvWinBadgeIcon.text = when {
            engine.puzzle.isBoss -> "👑"
            playMode == PlayMode.DAILY -> "🎯"
            stars == 3 -> "🏆"
            else -> "✨"
        }
        wb.tvWinTitle.text = title
        val qualityLabel = if (cleanSolve) "Perfect • No Hints" else "${engine.mistakesCount} Mistake(s)"
        wb.tvWinSubtitle.text = "${engine.puzzle.category.displayName} • $qualityLabel"

        fun syncWinDiamonds() {
            wb.tvWinSparksBadge.text = "💎 ${app.prefs.sparksBalance}"
            onSparksHudSync()
        }
        syncWinDiamonds()

        val starViews = listOf(wb.tvWinStar1, wb.tvWinStar2, wb.tvWinStar3)
        starViews.forEachIndexed { idxStar, tv ->
            val earned = idxStar < stars
            tv.text = if (earned) "★" else "☆"
            tv.setTextColor(
                if (earned) Color.parseColor("#F59E0B")
                else ContextCompat.getColor(activity, R.color.text_secondary)
            )
            if (earned) {
                tv.scaleX = 0.4f
                tv.scaleY = 0.4f
                tv.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .setStartDelay((idxStar * 110).toLong())
                    .setDuration(260L)
                    .start()
            }
        }

        wb.tvWinTimeValue.text = ThemeManager.formatDuration(elapsedMs)
        wb.tvWinMovesValue.text = engine.movesCount.toString()
        wb.tvWinRewardValue.text = "+$xpGain XP"
        wb.tvWinDiamondsBonusLabel.text = if (bonusSparks > 0) "+$bonusSparks 💎 Bonus" else "Rewards"

        if (worldProgressNote.isNotBlank()) {
            wb.tvWinNextNote.visibility = View.VISIBLE
            wb.tvWinNextNote.text = worldProgressNote
        } else {
            wb.tvWinNextNote.visibility = View.GONE
        }

        wb.btnWinNext.text = when (playMode) {
            PlayMode.DAILY -> "Done Today  ✓"
            PlayMode.ENDLESS_MASTERY -> "Next Stage  →"
            PlayMode.ZEN_PRACTICE -> "Next Drill  →"
            else -> if (currentLevelId >= 1050) "Finish Campaign" else "Next Level  →"
        }

        wb.btnWinNext.setOnClickListener {
            feedback.tap(it)
            winDialog.dismiss()
            onNextClicked()
        }

        wb.btnWinEarnDiamonds.setOnClickListener {
            feedback.tap(it)
            RewardedAdDialog.show(
                activity = activity,
                app = app,
                onDiamondsGranted = { granted ->
                    syncWinDiamonds()
                    Toast.makeText(activity, "💎 +$granted Diamonds claimed!", Toast.LENGTH_SHORT).show()
                },
                onUnavailable = { showEarnSparksOfflineInfo(activity) }
            )
        }

        wb.btnWinRestart.setOnClickListener {
            feedback.tap(it)
            winDialog.dismiss()
            onRestartClicked()
        }

        wb.btnWinShare.setOnClickListener {
            feedback.tap(it)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareSummary)
            }
            activity.startActivity(Intent.createChooser(shareIntent, "Share GlyphGrid Score"))
        }

        wb.btnWinHome.setOnClickListener {
            feedback.tap(it)
            winDialog.dismiss()
            onHomeClicked()
        }

        winDialog.show()
        return winDialog
    }
}
