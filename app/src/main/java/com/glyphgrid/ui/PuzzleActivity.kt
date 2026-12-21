package com.glyphgrid.ui

import android.animation.ObjectAnimator
import android.app.AlertDialog
import android.app.Dialog
import android.content.Intent
import android.graphics.Color
import android.graphics.RectF
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewTreeObserver
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.glyphgrid.GlyphGridApp
import com.glyphgrid.R
import com.glyphgrid.databinding.ActivityPuzzleBinding
import com.glyphgrid.engine.CellType
import com.glyphgrid.engine.Coord
import com.glyphgrid.engine.DifficultyTier
import com.glyphgrid.engine.EndlessGenerator
import com.glyphgrid.engine.HybridPuzzleEngine
import com.glyphgrid.engine.PlayMode
import com.glyphgrid.engine.ProgressiveHint
import com.glyphgrid.engine.PuzzleCategory
import com.glyphgrid.engine.PuzzleSpec
import com.glyphgrid.engine.SmartHintEngine
import com.glyphgrid.engine.StreakCalculator
import com.glyphgrid.engine.WorldUnlockRules
import com.glyphgrid.hooks.AnalyticsEvents
import com.glyphgrid.hooks.ReviewPromptHelper

class PuzzleActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_MODE = "extra_mode"
        const val EXTRA_LEVEL_ID = "extra_level_id"
        const val EXTRA_PRACTICE_TAG = "extra_practice_tag"
        private const val KEY_STATE = "saved_board_state"
        private const val KEY_ELAPSED = "saved_elapsed_ms"
        private const val KEY_LEVEL_ID = "saved_level_id"
        private const val KEY_ENDLESS_STAGE = "saved_endless_stage"
        private const val KEY_ENDLESS_LIVES = "saved_endless_lives"
        private const val KEY_RUSH_SCORE = "saved_rush_score"
        private const val KEY_RUSH_REM_MS = "saved_rush_rem_ms"
        private const val KEY_SESSION_SEED = "saved_session_seed"
    }

    private lateinit var binding: ActivityPuzzleBinding
    private lateinit var app: GlyphGridApp
    private lateinit var feedback: SoundHapticFeedback
    private lateinit var engine: HybridPuzzleEngine

    private var playMode = PlayMode.CAMPAIGN
    private var currentLevelId = 1
    private var practiceTag = "core_hybrid"
    private var endlessStage = 1
    private var endlessLives = 3
    private var sessionSeedBase = System.currentTimeMillis()
    private var rushScore = 0
    private var rushRemainingMs = 180_000L

    private var selectedCoord: Coord? = null
    private var selectedNodeId: String? = null
    private var selectedChainStep: Int? = null
    private var hintHighlightCoord: Coord? = null
    private var hintHighlightNodeId: String? = null
    private var hintHighlightStep: Int? = null
    private var notesMode = false
    private var isPausedByUser = false
    private var solveHandled = false
    private var keypadBuffer = StringBuilder()
    private var activeDialog: Dialog? = null

    private val scrollClipRect = RectF()
    private val scrollLoc = IntArray(2)
    private val scrollChangedListener = ViewTreeObserver.OnScrollChangedListener {
        if (::engine.isInitialized) updateConduitWires()
    }

    private var elapsedMs = 0L
    private var lastTickMs = 0L
    private val timerHandler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            val delta = now - lastTickMs
            lastTickMs = now
            if (!engine.isSolved && !isPausedByUser) {
                elapsedMs += delta
                if (playMode == PlayMode.QUICK_RUSH) {
                    rushRemainingMs = (rushRemainingMs - delta).coerceAtLeast(0L)
                    binding.tvTimer.text = ThemeManager.formatDuration(rushRemainingMs)
                    if (rushRemainingMs <= 0L) {
                        onRushTimeUp()
                        return
                    }
                } else {
                    binding.tvTimer.text = ThemeManager.formatDuration(elapsedMs)
                }
            }
            timerHandler.postDelayed(this, 500L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        app = application as GlyphGridApp
        ThemeManager.applyNightMode(app.prefs)
        super.onCreate(savedInstanceState)
        binding = ActivityPuzzleBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ThemeManager.setupEdgeToEdgeAndSystemBars(this, binding.puzzleRoot, app.prefs)
        ThemeManager.applyLargeFontsIfNeeded(binding.root, app.prefs)
        feedback = SoundHapticFeedback(app.prefs)

        val modeName = intent.getStringExtra(EXTRA_MODE) ?: PlayMode.CAMPAIGN.name
        playMode = PlayMode.values().firstOrNull { it.name == modeName } ?: PlayMode.CAMPAIGN
        practiceTag = intent.getStringExtra(EXTRA_PRACTICE_TAG) ?: "core_hybrid"
        currentLevelId = savedInstanceState?.getInt(KEY_LEVEL_ID)
            ?: intent.getIntExtra(EXTRA_LEVEL_ID, 1)
        elapsedMs = savedInstanceState?.getLong(KEY_ELAPSED) ?: 0L
        endlessStage = savedInstanceState?.getInt(KEY_ENDLESS_STAGE) ?: 1
        endlessLives = savedInstanceState?.getInt(KEY_ENDLESS_LIVES) ?: 3
        rushScore = savedInstanceState?.getInt(KEY_RUSH_SCORE) ?: 0
        rushRemainingMs = savedInstanceState?.getLong(KEY_RUSH_REM_MS) ?: 180_000L
        sessionSeedBase = savedInstanceState?.getLong(KEY_SESSION_SEED) ?: System.currentTimeMillis()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (isPausedByUser) {
                    persistActiveCampaignProgress()
                    finish()
                } else {
                    setPaused(true)
                }
            }
        })

        setupToolbarAndActions()
        setupKeypadListeners()
        binding.puzzleScrollView.viewTreeObserver.addOnScrollChangedListener(scrollChangedListener)
        loadPuzzle(savedInstanceState?.getString(KEY_STATE))

        if (!app.prefs.hasSeenHowToPlay && currentLevelId == 1 && playMode == PlayMode.CAMPAIGN) {
            app.prefs.hasSeenHowToPlay = true
            showHowToPlayDialog()
        }
    }

    private fun setupToolbarAndActions() {
        binding.btnBack.setOnClickListener {
            feedback.tap(it)
            setPaused(true)
        }
        binding.btnHelp.setOnClickListener {
            feedback.tap(it)
            showHowToPlayDialog()
        }
        binding.btnPause.setOnClickListener {
            feedback.tap(it)
            setPaused(true)
        }
        binding.btnResumeFromPause.setOnClickListener {
            feedback.tap(it)
            setPaused(false)
        }
        binding.btnPauseSound.setOnClickListener {
            app.prefs.soundEnabled = !app.prefs.soundEnabled
            updatePauseSoundLabel()
            feedback.tap(it)
        }
        binding.btnPauseSettings.setOnClickListener {
            feedback.tap(it)
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        binding.btnQuitFromPause.setOnClickListener {
            persistActiveCampaignProgress()
            finish()
        }
        binding.btnUndo.setOnClickListener {
            feedback.tap(it)
            if (engine.undo()) refreshAll()
        }
        binding.btnRedo.setOnClickListener {
            feedback.tap(it)
            if (engine.redo()) refreshAll()
        }
        binding.btnNotes.setOnClickListener {
            feedback.tap(it)
            notesMode = !notesMode
            updateNotesButton()
        }
        binding.btnHint.setOnClickListener {
            feedback.tap(it)
            openProgressiveHintDialog()
        }
        binding.tvSparksHud.setOnClickListener {
            feedback.tap(it)
            RewardedAdDialog.show(
                activity = this,
                app = app,
                onDiamondsGranted = { granted ->
                    binding.tvSparksHud.text = "💎${app.prefs.sparksBalance}"
                    Toast.makeText(this, "💎 +$granted Diamonds added!", Toast.LENGTH_SHORT).show()
                },
                onUnavailable = { PuzzleDialogs.showEarnSparksOfflineInfo(this) }
            )
        }
        binding.btnResetOrSubmit.setOnClickListener {
            feedback.tap(it)
            if (playMode == PlayMode.ENDLESS_MASTERY) {
                submitEndlessBoard()
            } else {
                val hadProgress = engine.movesCount > 0
                engine.resetBoard()
                hintHighlightCoord = null
                hintHighlightNodeId = null
                hintHighlightStep = null
                keypadBuffer.clear()
                refreshAll()
                if (hadProgress) {
                    Toast.makeText(this, "Board reset — tap Undo to restore", Toast.LENGTH_SHORT).show()
                }
            }
        }
        binding.btnEraseCell.setOnClickListener {
            feedback.tap(it)
            when {
                selectedNodeId != null -> {
                    keypadBuffer.clear()
                    engine.clearNodeAnswer(selectedNodeId!!)
                    updateKeypadPreview()
                }
                selectedChainStep != null -> engine.clearChainStep(selectedChainStep!!)
                selectedCoord != null -> engine.clearCell(selectedCoord!!)
            }
            refreshAll()
        }

        binding.clueNodeView.onNodeSelected = { nid ->
            feedback.tap(binding.clueNodeView)
            hintHighlightNodeId = null
            if (!engine.isNodeReadyForInput(nid)) {
                val node = engine.puzzle.nodes.firstOrNull { it.id == nid }
                val feed = node?.feedGridCell
                if (feed != null) {
                    selectedCoord = feed
                    selectedNodeId = null
                    hintHighlightCoord = feed
                }
                Toast.makeText(this, getString(R.string.puzzle_node_waiting_feed), Toast.LENGTH_SHORT).show()
            } else {
                selectedNodeId = nid
                selectedCoord = null
                keypadBuffer.clear()
                engine.getNodeAnswer(nid)?.let { keypadBuffer.append(it) }
                updateKeypadPreview()
            }
            refreshAll()
        }

        binding.hybridBoardView.onCellTapped = { coord ->
            feedback.tap(binding.hybridBoardView)
            hintHighlightCoord = null
            val cell = engine.getCell(coord)
            if (cell?.type == CellType.CONDUIT && cell.linkedNodeId != null) {
                val nid = cell.linkedNodeId
                if (engine.isNodeReadyForInput(nid)) {
                    selectedNodeId = nid
                    selectedCoord = null
                    keypadBuffer.clear()
                    engine.getNodeAnswer(nid)?.let { keypadBuffer.append(it) }
                    updateKeypadPreview()
                } else {
                    Toast.makeText(this, getString(R.string.puzzle_node_waiting_feed), Toast.LENGTH_SHORT).show()
                }
            } else if (coord == selectedCoord && engine.getDisplayValue(coord) != null && cell?.type == CellType.NUMBER_INPUT) {
                engine.clearCell(coord)
            } else {
                selectedCoord = coord
                selectedNodeId = null
            }
            refreshAll()
        }

        binding.cageBoardView.onCellTapped = { coord ->
            feedback.tap(binding.cageBoardView)
            hintHighlightCoord = null
            if (coord == selectedCoord && engine.getCageValue(coord) != null && !notesMode) {
                engine.clearCell(coord)
            } else {
                selectedCoord = coord
            }
            refreshAll()
        }

        binding.chainPathView.onStepTapped = { idx ->
            feedback.tap(binding.chainPathView)
            hintHighlightStep = null
            if (idx == selectedChainStep && engine.getChainStepValue(idx) != null) {
                engine.clearChainStep(idx)
            } else {
                selectedChainStep = idx
            }
            refreshAll()
        }

        binding.clueNodeView.onLayoutMeasured = { updateConduitWires() }
        binding.hybridBoardView.onLayoutMeasured = { updateConduitWires() }
    }

    private fun setupKeypadListeners() {
        binding.btnKeypadBackspace.setOnClickListener {
            feedback.tap(it)
            if (keypadBuffer.isNotEmpty()) {
                keypadBuffer.deleteCharAt(keypadBuffer.length - 1)
                updateKeypadPreview()
            }
        }
        binding.btnKeypadApply.setOnClickListener {
            val nid = selectedNodeId ?: return@setOnClickListener
            val valNum = keypadBuffer.toString().toIntOrNull()
            if (valNum == null) {
                feedback.error(it)
                return@setOnClickListener
            }
            engine.submitNodeAnswer(nid, valNum)
            if (engine.isNodeWrong(nid)) {
                feedback.error(it)
                animateErrorShake(binding.clueNodeView)
                logWeakMechanic()
            } else {
                feedback.tap(it)
                val nextInput = engine.puzzle.cells.firstOrNull { c ->
                    c.type == CellType.NUMBER_INPUT && engine.getDisplayValue(c.coord) == null
                }
                if (nextInput != null) {
                    selectedNodeId = null
                    selectedCoord = nextInput.coord
                }
            }
            refreshAll()
            if (engine.isSolved && playMode != PlayMode.ENDLESS_MASTERY) {
                onPuzzleSolved()
            }
        }
    }

    private fun setPaused(paused: Boolean) {
        isPausedByUser = paused
        binding.pauseOverlay.visibility = if (paused) View.VISIBLE else View.GONE
        binding.conduitOverlayView.visibility =
            if (paused || engine.puzzle.category != PuzzleCategory.HYBRID_CONDUIT) View.GONE else View.VISIBLE
        if (!paused) {
            lastTickMs = System.currentTimeMillis()
            binding.root.post { updateConduitWires() }
        } else {
            ThemeManager.applyAccentToPrimaryButton(binding.btnResumeFromPause, app.prefs)
            updatePauseSoundLabel()
        }
    }

    private fun updatePauseSoundLabel() {
        binding.btnPauseSound.text = if (app.prefs.soundEnabled) "🔊  Sound: ON" else "🔇  Sound: OFF"
    }

    private fun showHowToPlayDialog(autoShown: Boolean = false) {
        activeDialog?.dismiss()
        activeDialog = PuzzleDialogs.showTopicGuideDialog(
            activity = this,
            app = app,
            feedback = feedback,
            engine = engine,
            autoShown = autoShown,
            onDismissed = {
                if (autoShown && elapsedMs < 2000L) {
                    elapsedMs = 0L
                }
                lastTickMs = System.currentTimeMillis()
            }
        )
    }

    private fun loadPuzzle(restoredState: String?) {
        val spec: PuzzleSpec = when (playMode) {
            PlayMode.CAMPAIGN -> app.levels.getLevel(currentLevelId)
            PlayMode.DAILY -> EndlessGenerator.generateDailyPuzzle(StreakCalculator.todayLocalIso())
            PlayMode.ENDLESS_MASTERY -> EndlessGenerator.generateEndlessStage(endlessStage, sessionSeedBase)
            PlayMode.ZEN_PRACTICE -> EndlessGenerator.generatePracticePuzzle(practiceTag, sessionSeedBase)
            PlayMode.QUICK_RUSH -> EndlessGenerator.generateEndlessStage(rushScore / 100 + 1, sessionSeedBase + rushScore)
        }

        engine = HybridPuzzleEngine(
            puzzle = spec,
            playMode = playMode,
            hideErrorsUntilSubmit = (playMode == PlayMode.ENDLESS_MASTERY)
        )

        if (restoredState != null) {
            engine.restoreSerializedState(restoredState)
        } else if (playMode == PlayMode.CAMPAIGN) {
            val saved = app.db.getLevelProgress(currentLevelId)?.activeState
            engine.restoreSerializedState(saved)
        }

        selectedCoord = null
        selectedNodeId = null
        selectedChainStep = null
        notesMode = false
        solveHandled = false
        when (spec.category) {
            PuzzleCategory.PATTERN_SIGIL -> selectedNodeId = spec.nodes.firstOrNull()?.id
            PuzzleCategory.CAGE_DEDUCTION -> selectedCoord = Coord(0, 0)
            PuzzleCategory.CHAIN_PATH -> selectedChainStep = spec.chainPuzzle?.steps?.indexOfFirst { it.isBlank }?.takeIf { it >= 0 }
            PuzzleCategory.CROSS_GRID, PuzzleCategory.HYBRID_CONDUIT -> {
                val readyNode = spec.nodes.firstOrNull { engine.isNodeReadyForInput(it.id) && engine.getNodeAnswer(it.id) == null }
                if (readyNode != null) {
                    selectedNodeId = readyNode.id
                } else {
                    selectedCoord = spec.cells.firstOrNull { it.type == CellType.NUMBER_INPUT }?.coord
                }
            }
        }
        keypadBuffer.clear()
        hintHighlightCoord = null
        hintHighlightNodeId = null
        hintHighlightStep = null

        app.analytics.logEvent(
            AnalyticsEvents.LEVEL_START,
            mapOf("level_id" to spec.levelId, "mode" to playMode.name, "category" to spec.category.name)
        )
        refreshAll()

        if (engine.movesCount == 0 && !app.prefs.hasSeenTopicGuide(spec.category.name)) {
            binding.root.post {
                if (!isFinishing && !isDestroyed && !isPausedByUser &&
                    !app.prefs.hasSeenTopicGuide(engine.puzzle.category.name)
                ) {
                    showHowToPlayDialog(autoShown = true)
                }
            }
        }
    }

    private fun refreshAll() {
        val spec = engine.puzzle
        val accent = ThemeManager.accentColor(app.prefs)
        val fontMult = ThemeManager.fontMultiplier(app.prefs)

        ThemeManager.applyAccentToPrimaryButton(binding.btnHint, app.prefs)
        ThemeManager.applyAccentToPrimaryButton(binding.btnKeypadApply, app.prefs)
        binding.tvSparksHud.setTextColor(accent)

        val diffTier = DifficultyTier.fromScore(spec.difficultyScore)
        binding.tvDifficultyBadge.text = diffTier.label
        binding.tvDifficultyBadge.setTextColor(
            when (diffTier) {
                DifficultyTier.EASY -> ContextCompat.getColor(this, R.color.state_solved)
                DifficultyTier.AVERAGE -> ContextCompat.getColor(this, R.color.accent_amber)
                DifficultyTier.HARD -> ContextCompat.getColor(this, R.color.state_error)
            }
        )

        binding.tvLevelTitle.text = when (playMode) {
            PlayMode.CAMPAIGN -> getString(R.string.puzzle_level_format, spec.levelId)
            PlayMode.DAILY -> getString(R.string.home_daily_title)
            PlayMode.ENDLESS_MASTERY -> "Mastery Stage $endlessStage"
            PlayMode.ZEN_PRACTICE -> "Zen Drill"
            PlayMode.QUICK_RUSH -> "Blitz • $rushScore"
        }
        binding.tvBossTag.visibility = if (spec.isBoss) View.VISIBLE else View.GONE
        binding.tvBossTag.text = if (spec.isBoss) "BOSS +2💎" else getString(R.string.puzzle_boss_badge)
        binding.tvWorldSubtitle.text = when (playMode) {
            PlayMode.ENDLESS_MASTERY -> getString(R.string.endless_lives_format, endlessLives)
            PlayMode.ZEN_PRACTICE -> ThemeManager.readableMechanicTag(practiceTag)
            else -> "${spec.worldName} • ${spec.category.displayName}"
        }
        binding.tvSparksHud.text = "💎${app.prefs.sparksBalance}"

        // Show only the views needed for this puzzle category
        binding.clueNodeView.visibility =
            if (spec.category == PuzzleCategory.PATTERN_SIGIL || spec.category == PuzzleCategory.HYBRID_CONDUIT) View.VISIBLE else View.GONE
        binding.hybridBoardView.visibility =
            if (spec.category == PuzzleCategory.CROSS_GRID || spec.category == PuzzleCategory.HYBRID_CONDUIT) View.VISIBLE else View.GONE
        binding.cageBoardView.visibility =
            if (spec.category == PuzzleCategory.CAGE_DEDUCTION) View.VISIBLE else View.GONE
        binding.chainPathView.visibility =
            if (spec.category == PuzzleCategory.CHAIN_PATH) View.VISIBLE else View.GONE
        binding.conduitOverlayView.visibility =
            if (spec.category == PuzzleCategory.HYBRID_CONDUIT && !isPausedByUser) View.VISIBLE else View.GONE

        val notesSupported = spec.category in setOf(PuzzleCategory.CROSS_GRID, PuzzleCategory.HYBRID_CONDUIT, PuzzleCategory.CAGE_DEDUCTION)
        binding.btnNotes.visibility = if (notesSupported) View.VISIBLE else View.GONE

        binding.btnResetOrSubmit.text = if (playMode == PlayMode.ENDLESS_MASTERY) {
            getString(R.string.action_submit)
        } else {
            getString(R.string.action_reset)
        }
        binding.btnUndo.isEnabled = engine.canUndo()
        binding.btnUndo.alpha = if (engine.canUndo()) 1f else 0.45f
        binding.btnRedo.isEnabled = engine.canRedo()
        binding.btnRedo.alpha = if (engine.canRedo()) 1f else 0.45f
        updateNotesButton()

        if (binding.clueNodeView.visibility == View.VISIBLE) {
            binding.clueNodeView.bind(engine, selectedNodeId, hintHighlightNodeId, accent, fontMult)
        }
        if (binding.hybridBoardView.visibility == View.VISIBLE) {
            binding.hybridBoardView.bind(
                engine = engine,
                selectedCoord = selectedCoord,
                highlightedCoord = hintHighlightCoord,
                showPemdasBars = app.prefs.showPemdasBars,
                divisionSymbol = app.prefs.divisionSymbol,
                accentColor = accent,
                fontMult = fontMult
            )
        }
        if (binding.cageBoardView.visibility == View.VISIBLE) {
            binding.cageBoardView.bind(
                engine = engine,
                selectedCoord = selectedCoord,
                highlightedCoord = hintHighlightCoord,
                divisionSymbol = app.prefs.divisionSymbol,
                accentColor = accent,
                fontMult = fontMult
            )
        }
        if (binding.chainPathView.visibility == View.VISIBLE) {
            binding.chainPathView.bind(
                engine = engine,
                selectedStepIndex = selectedChainStep,
                highlightedStepIndex = hintHighlightStep,
                divisionSymbol = app.prefs.divisionSymbol,
                accentColor = accent,
                fontMult = fontMult
            )
        }

        renderInputDeck()
        binding.root.post { updateConduitWires() }
    }

    private fun updateNotesButton() {
        binding.btnNotes.text = if (notesMode) "Notes: ON" else getString(R.string.action_notes)
        if (notesMode) {
            binding.btnNotes.background = ContextCompat.getDrawable(this, R.drawable.bg_btn_primary)
            ThemeManager.applyAccentToPrimaryButton(binding.btnNotes, app.prefs)
        } else {
            binding.btnNotes.background = ContextCompat.getDrawable(this, R.drawable.bg_btn_outline)
            binding.btnNotes.setTextColor(ContextCompat.getColor(this, R.color.text_primary))
        }
    }

    private fun renderInputDeck() {
        val cat = engine.puzzle.category
        if (cat == PuzzleCategory.CAGE_DEDUCTION) {
            renderCageDigitPad()
            return
        }
        if (selectedNodeId != null || cat == PuzzleCategory.PATTERN_SIGIL) {
            renderTwoRowKeypad()
            return
        }

        binding.tvInputDeckTitle.text = if (notesMode) "Pencil Notes (Tap tile to toggle)" else getString(R.string.tray_label)
        binding.trayScroll.visibility = View.VISIBLE
        binding.nodeKeypadContainer.visibility = View.GONE

        binding.trayContainer.removeAllViews()
        val dp = resources.displayMetrics.density
        val available = engine.getAvailableTrayList()
        if (available.isEmpty()) {
            val tv = TextView(this).apply {
                text = "All tray tiles placed! Tap a cell to return a tile."
                setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
                setPadding((8 * dp).toInt(), (10 * dp).toInt(), (8 * dp).toInt(), (10 * dp).toInt())
            }
            binding.trayContainer.addView(tv)
            return
        }

        for (value in available) {
            val tileBtn = Button(this).apply {
                text = value.toString()
                textSize = 18f * ThemeManager.fontMultiplier(app.prefs).coerceAtMost(1.15f)
                setTypeface(null, android.graphics.Typeface.BOLD)
                isAllCaps = false
                background = ContextCompat.getDrawable(context, R.drawable.bg_btn_outline)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                val lp = LinearLayout.LayoutParams((56 * dp).toInt(), (50 * dp).toInt())
                lp.marginEnd = (8 * dp).toInt()
                layoutParams = lp
                setOnClickListener {
                    if (cat == PuzzleCategory.CHAIN_PATH) {
                        val targetStep = selectedChainStep
                            ?: engine.puzzle.chainPuzzle?.steps?.indices?.firstOrNull {
                                engine.puzzle.chainPuzzle!!.steps[it].isBlank && engine.getChainStepValue(it) == null
                            } ?: return@setOnClickListener
                        if (engine.placeChainTile(targetStep, value)) {
                            if (engine.isChainStepWrong(targetStep)) {
                                feedback.error(this)
                                animateErrorShake(binding.chainPathView)
                                logWeakMechanic()
                            } else {
                                feedback.tap(this)
                                selectedChainStep = engine.puzzle.chainPuzzle?.steps?.indices?.firstOrNull {
                                    engine.puzzle.chainPuzzle!!.steps[it].isBlank && engine.getChainStepValue(it) == null
                                }
                            }
                            refreshAll()
                            if (engine.isSolved && playMode != PlayMode.ENDLESS_MASTERY) onPuzzleSolved()
                        }
                        return@setOnClickListener
                    }

                    val target = selectedCoord
                        ?: engine.puzzle.cells.firstOrNull { c ->
                            c.type == CellType.NUMBER_INPUT && engine.getDisplayValue(c.coord) == null
                        }?.coord ?: return@setOnClickListener

                    if (notesMode) {
                        feedback.tap(this)
                        engine.togglePencilNote(target, value)
                        refreshAll()
                    } else if (engine.placeTile(target, value)) {
                        if (engine.isCellWrong(target)) {
                            feedback.error(this)
                            animateErrorShake(binding.hybridBoardView)
                            logWeakMechanic()
                        } else {
                            feedback.tap(this)
                            val nextCell = engine.puzzle.cells.firstOrNull { c ->
                                c.type == CellType.NUMBER_INPUT && engine.getDisplayValue(c.coord) == null
                            }
                            val newlyReadyNode = engine.puzzle.nodes.firstOrNull { n ->
                                engine.isNodeReadyForInput(n.id) && engine.getNodeAnswer(n.id) == null
                            }
                            if (newlyReadyNode != null) {
                                selectedNodeId = newlyReadyNode.id
                                selectedCoord = null
                                keypadBuffer.clear()
                            } else if (nextCell != null) {
                                selectedCoord = nextCell.coord
                            }
                        }
                        refreshAll()
                        if (engine.isSolved && playMode != PlayMode.ENDLESS_MASTERY) onPuzzleSolved()
                    }
                }
            }
            binding.trayContainer.addView(tileBtn)
        }
    }

    private fun renderCageDigitPad() {
        val n = engine.puzzle.cagePuzzle?.size ?: 3
        binding.tvInputDeckTitle.text = if (notesMode) "Pencil Notes (1–$n)" else "Tap Digit (1–$n)"
        binding.trayScroll.visibility = View.GONE
        binding.nodeKeypadContainer.visibility = View.VISIBLE
        binding.keypadPreviewBar.visibility = View.GONE
        binding.keypadDigitsRow2.visibility = View.GONE
        binding.keypadDigitsRow1.removeAllViews()

        val dp = resources.displayMetrics.density
        for (d in 1..n) {
            val btn = Button(this).apply {
                text = d.toString()
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                isAllCaps = false
                background = ContextCompat.getDrawable(context, R.drawable.bg_btn_outline)
                setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                val lp = LinearLayout.LayoutParams(0, (50 * dp).toInt(), 1f)
                lp.marginEnd = if (d < n) (6 * dp).toInt() else 0
                layoutParams = lp
                setOnClickListener {
                    val target = selectedCoord ?: Coord(0, 0)
                    if (notesMode) {
                        feedback.tap(this)
                        engine.togglePencilNote(target, d)
                        refreshAll()
                    } else if (engine.placeCageDigit(target, d)) {
                        if (engine.isCellWrong(target)) {
                            feedback.error(this)
                            animateErrorShake(binding.cageBoardView)
                            logWeakMechanic()
                        } else {
                            feedback.tap(this)
                            // Advance to next empty cell in grid
                            val next = (0 until n).flatMap { r -> (0 until n).map { c -> Coord(r, c) } }
                                .firstOrNull { engine.getCageValue(it) == null }
                            if (next != null) selectedCoord = next
                        }
                        refreshAll()
                        if (engine.isSolved && playMode != PlayMode.ENDLESS_MASTERY) onPuzzleSolved()
                    }
                }
            }
            binding.keypadDigitsRow1.addView(btn)
        }
    }

    private fun renderTwoRowKeypad() {
        val nid = selectedNodeId ?: engine.puzzle.nodes.firstOrNull()?.id
        selectedNodeId = nid
        binding.tvInputDeckTitle.text = if (engine.puzzle.category == PuzzleCategory.PATTERN_SIGIL) {
            "Enter Pattern Answer (?)"
        } else {
            "${getString(R.string.keypad_label)} (${nid ?: "N1"})"
        }
        binding.trayScroll.visibility = View.GONE
        binding.nodeKeypadContainer.visibility = View.VISIBLE
        binding.keypadPreviewBar.visibility = View.VISIBLE
        binding.keypadDigitsRow2.visibility = View.VISIBLE
        updateKeypadPreview()

        val dp = resources.displayMetrics.density
        val rows = listOf(1..5, listOf(6, 7, 8, 9, 0))
        val containers = listOf(binding.keypadDigitsRow1, binding.keypadDigitsRow2)
        rows.forEachIndexed { rIdx, digits ->
            val rowView = containers[rIdx]
            rowView.removeAllViews()
            digits.forEachIndexed { i, d ->
                val btn = Button(this).apply {
                    text = d.toString()
                    textSize = 17f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    isAllCaps = false
                    background = ContextCompat.getDrawable(context, R.drawable.bg_btn_outline)
                    setTextColor(ContextCompat.getColor(context, R.color.text_primary))
                    val lp = LinearLayout.LayoutParams(0, (46 * dp).toInt(), 1f)
                    lp.marginEnd = if (i < 4) (5 * dp).toInt() else 0
                    layoutParams = lp
                    setOnClickListener {
                        feedback.tap(this)
                        if (keypadBuffer.length < 3) {
                            keypadBuffer.append(d)
                            updateKeypadPreview()
                        }
                    }
                }
                rowView.addView(btn)
            }
        }
    }

    private fun updateKeypadPreview() {
        binding.tvKeypadPreview.text = if (keypadBuffer.isEmpty()) "?" else keypadBuffer.toString()
    }

    private fun updateConduitWires() {
        if (isPausedByUser || engine.puzzle.category != PuzzleCategory.HYBRID_CONDUIT) return
        binding.puzzleScrollView.getLocationInWindow(scrollLoc)
        scrollClipRect.set(
            scrollLoc[0].toFloat(),
            scrollLoc[1].toFloat(),
            (scrollLoc[0] + binding.puzzleScrollView.width).toFloat(),
            (scrollLoc[1] + binding.puzzleScrollView.height).toFloat()
        )

        val wires = ArrayList<ConduitOverlayView.ConduitWire>()
        for (node in engine.puzzle.nodes) {
            val linkGrid = node.linkedGridCell
            if (linkGrid != null) {
                val from = binding.clueNodeView.getOutputPortInWindow(node.id)
                val to = binding.hybridBoardView.getCellCenterInWindow(linkGrid)
                if (from != null && to != null) {
                    wires.add(
                        ConduitOverlayView.ConduitWire(
                            fromWindow = from,
                            toWindow = to,
                            active = engine.getNodeAnswer(node.id) != null,
                            isFeedToNode = false
                        )
                    )
                }
            }
            val feedGrid = node.feedGridCell
            if (feedGrid != null) {
                val from = binding.hybridBoardView.getCellCenterInWindow(feedGrid)
                val to = binding.clueNodeView.getInputPortInWindow(node.id)
                if (from != null && to != null) {
                    wires.add(
                        ConduitOverlayView.ConduitWire(
                            fromWindow = from,
                            toWindow = to,
                            active = engine.getDisplayValue(feedGrid) != null,
                            isFeedToNode = true
                        )
                    )
                }
            }
        }
        binding.conduitOverlayView.setWires(wires, scrollClipRect)
    }

    private fun openProgressiveHintDialog() {
        activeDialog?.dismiss()
        activeDialog = PuzzleDialogs.showProgressiveHintDialog(
            activity = this,
            app = app,
            feedback = feedback,
            engine = engine,
            playMode = playMode,
            onHighlightChanged = { hint ->
                hintHighlightCoord = hint.highlightCoord
                hintHighlightNodeId = hint.highlightNodeId
                hintHighlightStep = hint.highlightStepIndex
                refreshAll()
            },
            onSparksHudSync = { binding.tvSparksHud.text = "💎${app.prefs.sparksBalance}" },
            onLogWeakMechanic = { logWeakMechanic() },
            onFillNodeAnswer = { nodeId, ans ->
                selectedNodeId = nodeId
                selectedCoord = null
                keypadBuffer.clear()
                keypadBuffer.append(ans)
                refreshAll()
            },
            onApplyBoardHint = { hint ->
                engine.applyHintSolutionMove(hint)
                refreshAll()
            },
            onPuzzleSolved = { onPuzzleSolved() }
        )
    }

    private fun submitEndlessBoard() {
        if (!engine.isBoardFilled()) {
            Toast.makeText(this, "Complete all blanks before submitting.", Toast.LENGTH_SHORT).show()
            return
        }
        if (engine.submitBoard()) {
            onPuzzleSolved()
        } else {
            feedback.error(binding.puzzlePlayRoot)
            endlessLives -= 1
            logWeakMechanic()
            val diagText = engine.lastSubmittedDiagnostics.joinToString("\n") { d ->
                val mark = if (d.isCorrect) "✓" else "✕"
                "$mark ${d.equationId}: ${d.expressionText}"
            }
            activeDialog?.dismiss()
            if (endlessLives <= 0) {
                app.analytics.logEvent(AnalyticsEvents.LEVEL_FAIL, mapOf("stage" to endlessStage))
                activeDialog = AlertDialog.Builder(this)
                    .setTitle("Mastery Run Ended (Chain: ${endlessStage - 1})")
                    .setMessage("Line-by-line check:\n\n$diagText")
                    .setPositiveButton("Restart Run") { _, _ ->
                        endlessStage = 1
                        endlessLives = 3
                        sessionSeedBase = System.currentTimeMillis()
                        loadPuzzle(null)
                    }
                    .setNegativeButton(getString(R.string.win_back_home)) { _, _ -> finish() }
                    .setCancelable(false)
                    .show()
            } else {
                refreshAll()
                activeDialog = AlertDialog.Builder(this)
                    .setTitle(getString(R.string.endless_fail_title))
                    .setMessage("$diagText\n\n${getString(R.string.endless_lives_format, endlessLives)}")
                    .setPositiveButton("Keep Fixing", null)
                    .show()
            }
        }
    }

    private fun onPuzzleSolved() {
        if (solveHandled) return
        solveHandled = true
        feedback.success(binding.puzzlePlayRoot)
        binding.confettiBurstView.burst()
        val stars = engine.computeStars()
        val xpGain = 25 + stars * 10 + (if (engine.puzzle.isBoss) 35 else 0)
        app.prefs.xp += xpGain

        var bonusSparks = if (engine.puzzle.isBoss) 2 else 0
        val cleanSolve = (engine.mistakesCount == 0 && engine.hintsUsedCount == 0)
        bonusSparks += app.prefs.recordDailyQuestProgress(
            isCleanSolve = cleanSolve,
            isDailyChallenge = (playMode == PlayMode.DAILY)
        )

        when (playMode) {
            PlayMode.CAMPAIGN -> {
                app.db.recordLevelCompletion(
                    levelId = currentLevelId,
                    stars = stars,
                    timeMs = elapsedMs,
                    moves = engine.movesCount,
                    hintsUsed = engine.hintsUsedCount,
                    mistakes = engine.mistakesCount
                )
                if (currentLevelId >= app.prefs.lastActiveLevelId) {
                    app.prefs.lastActiveLevelId = currentLevelId + 1
                }
                if (currentLevelId % 10 == 0) bonusSparks += 1
                if (currentLevelId % 50 == 0) app.prefs.streakFreezes += 1

                app.db.unlockBadge("first_hybrid")
                if (engine.puzzle.isBoss) app.db.unlockBadge("boss_slayer")
                if (currentLevelId >= 50) app.db.unlockBadge("world_1_clear")
                if (app.db.getAggregateStats().solvedCount >= 100) app.db.unlockBadge("century_solver")
            }

            PlayMode.DAILY -> {
                val todayIso = StreakCalculator.todayLocalIso()
                val streakRes = app.prefs.applyDailyStreak(todayIso)
                app.db.saveDailyCompletion(todayIso, engine.puzzle.seed, elapsedMs, streakRes.usedFreeze)
                bonusSparks += 3
                if (streakRes.newStreak >= 3) app.db.unlockBadge("streak_3")
                if (streakRes.newStreak >= 7) {
                    app.db.unlockBadge("streak_7")
                    app.prefs.streakFreezes += 1
                    bonusSparks += 5
                }
                app.analytics.logEvent(AnalyticsEvents.DAILY_COMPLETE, mapOf("streak" to streakRes.newStreak))
                app.analytics.logEvent(AnalyticsEvents.STREAK_EXTENDED, mapOf("streak" to streakRes.newStreak))
            }

            PlayMode.ENDLESS_MASTERY -> {
                if (endlessStage > app.prefs.bestEndlessChain) app.prefs.bestEndlessChain = endlessStage
                if (endlessStage >= 5) app.db.unlockBadge("endless_5")
                bonusSparks += 1
            }

            PlayMode.QUICK_RUSH -> {
                val pts = 100 + stars * 25
                rushScore += pts
                if (rushScore > app.prefs.bestRushScore) app.prefs.bestRushScore = rushScore
                app.prefs.sparksBalance += bonusSparks
                Toast.makeText(this, "✓ +$pts pts! Score: $rushScore", Toast.LENGTH_SHORT).show()
                loadPuzzle(null)
                return
            }

            PlayMode.ZEN_PRACTICE -> {
                bonusSparks += 1
                sessionSeedBase = System.currentTimeMillis()
            }
        }

        app.prefs.sparksBalance += bonusSparks
        app.analytics.logEvent(
            AnalyticsEvents.LEVEL_COMPLETE,
            mapOf("level_id" to engine.puzzle.levelId, "stars" to stars, "mode" to playMode.name)
        )

        val isWorldEnd = (playMode == PlayMode.CAMPAIGN && currentLevelId % 50 == 0)
        val title = when {
            playMode == PlayMode.CAMPAIGN && currentLevelId == 1050 -> "Grand Atelier Complete!"
            engine.puzzle.isBoss -> getString(R.string.win_boss_title)
            playMode == PlayMode.DAILY -> "Daily Quest Cleared!"
            else -> getString(R.string.win_title)
        }
        val idx = app.levels.getIndex()
        val nextEntry = if (playMode == PlayMode.CAMPAIGN) {
            idx.levels.firstOrNull { it.levelId == currentLevelId + 1 }
        } else null
        val worldProgressNote = if (nextEntry != null && nextEntry.worldId > engine.puzzle.worldId) {
            val progress = app.db.getAllProgressMap()
            val starsPerWorld = idx.worlds.associate { w ->
                w.worldId to (w.startLevel..w.endLevel).sumOf { lid -> progress[lid]?.stars ?: 0 }
            }
            val nextWorldName = idx.worlds.firstOrNull { it.worldId == nextEntry.worldId }?.name ?: ""
            if (WorldUnlockRules.isWorldUnlocked(nextEntry.worldId, idx.worlds, starsPerWorld)) {
                "🎉 World ${nextEntry.worldId} Unlocked: $nextWorldName!"
            } else {
                val req = WorldUnlockRules.requiredStarsInPrevWorld(nextEntry.worldId, idx.worlds)
                val cur = starsPerWorld[engine.puzzle.worldId] ?: 0
                "🔒 Earn $req ★ in W${engine.puzzle.worldId} ($cur/$req ★) to unlock W${nextEntry.worldId}"
            }
        } else if (nextEntry != null) {
            "Up Next: Lv ${nextEntry.levelId} • ${nextEntry.category.displayName}"
        } else if (playMode == PlayMode.ENDLESS_MASTERY) {
            "Streak Chain: Stage $endlessStage Complete"
        } else {
            ""
        }

        val shareSummary = buildShareSummary(stars)
        activeDialog?.dismiss()
        activeDialog = PuzzleDialogs.showLevelPassedDialog(
            activity = this,
            app = app,
            feedback = feedback,
            engine = engine,
            playMode = playMode,
            currentLevelId = currentLevelId,
            elapsedMs = elapsedMs,
            stars = stars,
            xpGain = xpGain,
            bonusSparks = bonusSparks,
            cleanSolve = cleanSolve,
            title = title,
            worldProgressNote = worldProgressNote,
            shareSummary = shareSummary,
            onSparksHudSync = { binding.tvSparksHud.text = "💎${app.prefs.sparksBalance}" },
            onNextClicked = {
                app.monetization.maybeShowMilestoneInterstitial(currentLevelId, isWorldEnd) {
                    when (playMode) {
                        PlayMode.CAMPAIGN -> {
                            val nextId = currentLevelId + 1
                            if (nextId > 1050) {
                                finish()
                                return@maybeShowMilestoneInterstitial
                            }
                            val nextW = idx.worlds.firstOrNull { nextId in it.startLevel..it.endLevel }
                            if (nextW != null) {
                                val progress = app.db.getAllProgressMap()
                                val starsPerWorld = idx.worlds.associate { w ->
                                    w.worldId to (w.startLevel..w.endLevel).sumOf { lid -> progress[lid]?.stars ?: 0 }
                                }
                                if (!WorldUnlockRules.isWorldUnlocked(nextW.worldId, idx.worlds, starsPerWorld)) {
                                    val req = WorldUnlockRules.requiredStarsInPrevWorld(nextW.worldId, idx.worlds)
                                    val cur = starsPerWorld[nextW.worldId - 1] ?: 0
                                    Toast.makeText(
                                        this,
                                        "🔒 Earn $req ★ in W${nextW.worldId - 1} ($cur/$req ★) to unlock W${nextW.worldId}!",
                                        Toast.LENGTH_LONG
                                    ).show()
                                    startActivity(Intent(this, WorldsActivity::class.java))
                                    finish()
                                    return@maybeShowMilestoneInterstitial
                                }
                            }
                            currentLevelId = nextId
                            resetTimerAndHighlights()
                            loadPuzzle(null)
                        }
                        PlayMode.ENDLESS_MASTERY -> {
                            endlessStage += 1
                            resetTimerAndHighlights()
                            loadPuzzle(null)
                        }
                        PlayMode.ZEN_PRACTICE -> {
                            resetTimerAndHighlights()
                            loadPuzzle(null)
                        }
                        else -> finish()
                    }
                    maybeShowPositiveReviewPrompt(engine.puzzle.isBoss || isWorldEnd)
                }
            },
            onRestartClicked = {
                if (playMode == PlayMode.CAMPAIGN) {
                    app.db.saveActiveBoardState(currentLevelId, null)
                }
                resetTimerAndHighlights()
                loadPuzzle(null)
                engine.resetBoard()
                refreshAll()
            },
            onHomeClicked = { finish() }
        )
    }

    private fun resetTimerAndHighlights() {
        elapsedMs = 0L
        lastTickMs = System.currentTimeMillis()
        hintHighlightCoord = null
        hintHighlightNodeId = null
        hintHighlightStep = null
        keypadBuffer.clear()
    }

    private fun buildShareSummary(stars: Int): String {
        val starIcons = "★".repeat(stars) + "☆".repeat(3 - stars)
        val timeText = ThemeManager.formatDuration(elapsedMs)
        val playUrl = "https://play.google.com/store/apps/details?id=$packageName"
        return when (playMode) {
            PlayMode.DAILY -> "🧩 GlyphGrid Daily (${StreakCalculator.todayLocalIso()}) $starIcons\n⏱ Solved in $timeText • 🔥 ${app.prefs.currentStreak}-day streak!\nCan you beat my time? $playUrl"
            PlayMode.ENDLESS_MASTERY -> "🧩 GlyphGrid Mastery Stage $endlessStage $starIcons ($timeText)\nTry beating this: $playUrl"
            else -> "🧩 GlyphGrid Lv ${engine.puzzle.levelId} (${engine.puzzle.category.displayName}) $starIcons\n⏱ Solved in $timeText • Can you beat my score? $playUrl"
        }
    }

    private fun onRushTimeUp() {
        if (rushScore > app.prefs.bestRushScore) app.prefs.bestRushScore = rushScore
        activeDialog?.dismiss()
        activeDialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.rush_time_over, rushScore))
            .setMessage("Best Blitz Score: ${app.prefs.bestRushScore}")
            .setPositiveButton("Play Again") { _, _ ->
                rushScore = 0
                rushRemainingMs = 180_000L
                sessionSeedBase = System.currentTimeMillis()
                loadPuzzle(null)
            }
            .setNegativeButton(getString(R.string.win_back_home)) { _, _ -> finish() }
            .setCancelable(false)
            .show()
    }

    private fun maybeShowPositiveReviewPrompt(isMilestone: Boolean) {
        val solvedCount = app.db.getAggregateStats().solvedCount
        if (ReviewPromptHelper.shouldPromptAfterMilestone(
                solvedCount = solvedCount,
                alreadyShown = app.prefs.reviewPromptShown
            )
        ) {
            app.prefs.reviewPromptShown = true
            activeDialog?.dismiss()
            activeDialog = AlertDialog.Builder(this)
                .setTitle(getString(R.string.review_prompt_title))
                .setMessage(getString(R.string.review_prompt_body))
                .setPositiveButton(getString(R.string.review_prompt_yes)) { _, _ ->
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")))
                    } catch (_: Throwable) {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
                    }
                }
                .setNegativeButton(getString(R.string.review_prompt_later), null)
                .show()
        }
    }

    private fun animateErrorShake(target: View) {
        val dp = resources.displayMetrics.density
        ObjectAnimator.ofFloat(target, "translationX", 0f, -7f * dp, 7f * dp, -5f * dp, 5f * dp, 0f).apply {
            duration = 240L
            start()
        }
    }

    private fun logWeakMechanic() {
        app.db.logMistakeOrHint(engine.puzzle.levelId, engine.puzzle.mechanicTags)
    }

    private fun persistActiveCampaignProgress() {
        if (playMode == PlayMode.CAMPAIGN && ::engine.isInitialized && !engine.isSolved) {
            app.db.saveActiveBoardState(currentLevelId, engine.serializeState())
        }
    }

    override fun onResume() {
        super.onResume()
        if (::engine.isInitialized) {
            refreshAll()
            updatePauseSoundLabel()
        }
        lastTickMs = System.currentTimeMillis()
        timerHandler.postDelayed(timerRunnable, 500L)
    }

    override fun onPause() {
        super.onPause()
        timerHandler.removeCallbacks(timerRunnable)
        persistActiveCampaignProgress()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::engine.isInitialized) outState.putString(KEY_STATE, engine.serializeState())
        outState.putLong(KEY_ELAPSED, elapsedMs)
        outState.putInt(KEY_LEVEL_ID, currentLevelId)
        outState.putInt(KEY_ENDLESS_STAGE, endlessStage)
        outState.putInt(KEY_ENDLESS_LIVES, endlessLives)
        outState.putInt(KEY_RUSH_SCORE, rushScore)
        outState.putLong(KEY_RUSH_REM_MS, rushRemainingMs)
        outState.putLong(KEY_SESSION_SEED, sessionSeedBase)
    }

    override fun onDestroy() {
        super.onDestroy()
        binding.puzzleScrollView.viewTreeObserver.removeOnScrollChangedListener(scrollChangedListener)
        timerHandler.removeCallbacksAndMessages(null)
        activeDialog?.dismiss()
        activeDialog = null
        feedback.release()
    }
}
