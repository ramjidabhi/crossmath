package com.glyphgrid.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local offline-first SQLite database storing:
 *  - level_progress (stars, best times, active mid-board state for instant resume)
 *  - mistake_log (mechanic tags for adaptive "Practice Weak Spots" drills)
 *  - daily_history (YYYY-MM-DD local date completions & freeze usage)
 *  - badges (milestone achievements)
 */
class GlyphDbHelper(context: Context) : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    data class LevelProgress(
        val levelId: Int,
        val completed: Boolean,
        val stars: Int,
        val bestTimeMs: Long,
        val bestMoves: Int,
        val hintsUsed: Int,
        val mistakesCount: Int,
        val activeState: String?
    )

    data class DailyRecord(
        val localDate: String,
        val completed: Boolean,
        val timeMs: Long,
        val usedFreeze: Boolean
    )

    data class AggregateStats(
        val solvedCount: Int,
        val totalStars: Int,
        val fastestSolveMs: Long,
        val avgSolveMs: Long,
        val avgHints: Double,
        val totalMistakes: Int,
        val accuracyPercent: Int
    )

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE level_progress (
                level_id INTEGER PRIMARY KEY,
                completed INTEGER NOT NULL DEFAULT 0,
                stars INTEGER NOT NULL DEFAULT 0,
                best_time_ms INTEGER NOT NULL DEFAULT 0,
                best_moves INTEGER NOT NULL DEFAULT 0,
                hints_used INTEGER NOT NULL DEFAULT 0,
                mistakes_count INTEGER NOT NULL DEFAULT 0,
                active_state TEXT,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE mistake_log (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                level_id INTEGER NOT NULL,
                mechanic_tag TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE daily_history (
                local_date TEXT PRIMARY KEY,
                seed INTEGER NOT NULL,
                completed INTEGER NOT NULL DEFAULT 0,
                time_ms INTEGER NOT NULL DEFAULT 0,
                used_freeze INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE badges (
                badge_id TEXT PRIMARY KEY,
                unlocked_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX idx_mistake_tag ON mistake_log(mechanic_tag)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Additive schema migrations only
    }

    fun getLevelProgress(levelId: Int): LevelProgress? {
        val db = readableDatabase
        db.rawQuery(
            "SELECT level_id, completed, stars, best_time_ms, best_moves, hints_used, mistakes_count, active_state FROM level_progress WHERE level_id = ?",
            arrayOf(levelId.toString())
        ).use { c ->
            if (!c.moveToFirst()) return null
            return LevelProgress(
                levelId = c.getInt(0),
                completed = c.getInt(1) == 1,
                stars = c.getInt(2),
                bestTimeMs = c.getLong(3),
                bestMoves = c.getInt(4),
                hintsUsed = c.getInt(5),
                mistakesCount = c.getInt(6),
                activeState = c.getString(7)
            )
        }
    }

    fun getAllProgressMap(): Map<Int, LevelProgress> {
        val map = HashMap<Int, LevelProgress>()
        readableDatabase.rawQuery(
            "SELECT level_id, completed, stars, best_time_ms, best_moves, hints_used, mistakes_count, active_state FROM level_progress",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val lp = LevelProgress(
                    levelId = c.getInt(0),
                    completed = c.getInt(1) == 1,
                    stars = c.getInt(2),
                    bestTimeMs = c.getLong(3),
                    bestMoves = c.getInt(4),
                    hintsUsed = c.getInt(5),
                    mistakesCount = c.getInt(6),
                    activeState = c.getString(7)
                )
                map[lp.levelId] = lp
            }
        }
        return map
    }

    fun saveActiveBoardState(levelId: Int, serializedState: String?) {
        val existing = getLevelProgress(levelId)
        val cv = ContentValues().apply {
            put("level_id", levelId)
            put("completed", if (existing?.completed == true) 1 else 0)
            put("stars", existing?.stars ?: 0)
            put("best_time_ms", existing?.bestTimeMs ?: 0L)
            put("best_moves", existing?.bestMoves ?: 0)
            put("hints_used", existing?.hintsUsed ?: 0)
            put("mistakes_count", existing?.mistakesCount ?: 0)
            put("active_state", serializedState)
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("level_progress", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun recordLevelCompletion(
        levelId: Int,
        stars: Int,
        timeMs: Long,
        moves: Int,
        hintsUsed: Int,
        mistakes: Int
    ) {
        val existing = getLevelProgress(levelId)
        val bestStars = maxOf(existing?.stars ?: 0, stars)
        val bestTime = if (existing != null && existing.bestTimeMs > 0) minOf(existing.bestTimeMs, timeMs) else timeMs
        val bestMoves = if (existing != null && existing.bestMoves > 0) minOf(existing.bestMoves, moves) else moves

        val cv = ContentValues().apply {
            put("level_id", levelId)
            put("completed", 1)
            put("stars", bestStars)
            put("best_time_ms", bestTime)
            put("best_moves", bestMoves)
            put("hints_used", hintsUsed)
            put("mistakes_count", mistakes)
            putNull("active_state")
            put("updated_at", System.currentTimeMillis())
        }
        writableDatabase.insertWithOnConflict("level_progress", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun logMistakeOrHint(levelId: Int, tags: List<String>) {
        val db = writableDatabase
        val now = System.currentTimeMillis()
        db.beginTransaction()
        try {
            for (tag in tags) {
                val cv = ContentValues().apply {
                    put("level_id", levelId)
                    put("mechanic_tag", tag)
                    put("created_at", now)
                }
                db.insert("mistake_log", null, cv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun getWeakestMechanicTags(limit: Int = 4): List<Pair<String, Int>> {
        val result = ArrayList<Pair<String, Int>>()
        readableDatabase.rawQuery(
            "SELECT mechanic_tag, COUNT(*) as cnt FROM mistake_log GROUP BY mechanic_tag ORDER BY cnt DESC LIMIT ?",
            arrayOf(limit.toString())
        ).use { c ->
            while (c.moveToNext()) {
                result.add(c.getString(0) to c.getInt(1))
            }
        }
        return result
    }

    fun saveDailyCompletion(localDate: String, seed: Long, timeMs: Long, usedFreeze: Boolean) {
        val cv = ContentValues().apply {
            put("local_date", localDate)
            put("seed", seed)
            put("completed", 1)
            put("time_ms", timeMs)
            put("used_freeze", if (usedFreeze) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("daily_history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun isDailyCompleted(localDate: String): Boolean {
        readableDatabase.rawQuery(
            "SELECT completed FROM daily_history WHERE local_date = ?",
            arrayOf(localDate)
        ).use { c ->
            return c.moveToFirst() && c.getInt(0) == 1
        }
    }

    fun getDailyMonthRecords(yearMonthPrefix: String): Map<String, DailyRecord> {
        val map = HashMap<String, DailyRecord>()
        readableDatabase.rawQuery(
            "SELECT local_date, completed, time_ms, used_freeze FROM daily_history WHERE local_date LIKE ?",
            arrayOf("$yearMonthPrefix%")
        ).use { c ->
            while (c.moveToNext()) {
                val rec = DailyRecord(
                    localDate = c.getString(0),
                    completed = c.getInt(1) == 1,
                    timeMs = c.getLong(2),
                    usedFreeze = c.getInt(3) == 1
                )
                map[rec.localDate] = rec
            }
        }
        return map
    }

    fun unlockBadge(badgeId: String): Boolean {
        val cv = ContentValues().apply {
            put("badge_id", badgeId)
            put("unlocked_at", System.currentTimeMillis())
        }
        val row = writableDatabase.insertWithOnConflict("badges", null, cv, SQLiteDatabase.CONFLICT_IGNORE)
        return row != -1L
    }

    fun getUnlockedBadges(): Set<String> {
        val set = HashSet<String>()
        readableDatabase.rawQuery("SELECT badge_id FROM badges", null).use { c ->
            while (c.moveToNext()) set.add(c.getString(0))
        }
        return set
    }

    fun getAggregateStats(): AggregateStats {
        readableDatabase.rawQuery(
            """
            SELECT
                COUNT(*),
                COALESCE(SUM(stars), 0),
                COALESCE(MIN(NULLIF(best_time_ms, 0)), 0),
                COALESCE(AVG(NULLIF(best_time_ms, 0)), 0),
                COALESCE(AVG(hints_used), 0),
                COALESCE(SUM(mistakes_count), 0),
                COALESCE(SUM(best_moves), 0)
            FROM level_progress WHERE completed = 1
            """.trimIndent(),
            null
        ).use { c ->
            if (!c.moveToFirst()) return AggregateStats(0, 0, 0, 0, 0.0, 0, 100)
            val solved = c.getInt(0)
            val stars = c.getInt(1)
            val fastest = c.getLong(2)
            val avgMs = c.getLong(3)
            val avgHints = c.getDouble(4)
            val mistakes = c.getInt(5)
            val moves = c.getInt(6).coerceAtLeast(1)
            val acc = if (solved == 0) 100 else (((moves - mistakes).coerceAtLeast(0) * 100.0) / moves).toInt().coerceIn(0, 100)
            return AggregateStats(solved, stars, fastest, avgMs, avgHints, mistakes, acc)
        }
    }

    fun clearAllProgress() {
        writableDatabase.apply {
            beginTransaction()
            try {
                delete("level_progress", null, null)
                delete("mistake_log", null, null)
                delete("daily_history", null, null)
                delete("badges", null, null)
                setTransactionSuccessful()
            } finally {
                endTransaction()
            }
        }
    }

    companion object {
        private const val DB_NAME = "glyphgrid_local.db"
        private const val DB_VERSION = 1
    }
}
