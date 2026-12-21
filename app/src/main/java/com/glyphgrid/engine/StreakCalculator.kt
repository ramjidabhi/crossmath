package com.glyphgrid.engine

import java.util.Calendar
import java.util.TimeZone

/**
 * Timezone-safe calendar streak calculator using pure Gregorian Julian Day Numbers.
 * Prevents midnight UTC-shift bugs and handles Streak Freeze recovery cleanly on API 23+.
 */
object StreakCalculator {

    data class StreakResult(
        val newStreak: Int,
        val freezesRemaining: Int,
        val usedFreeze: Boolean,
        val lastCompletedDate: String
    )

    fun todayLocalIso(nowMillis: Long = System.currentTimeMillis(), tz: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(tz)
        cal.timeInMillis = nowMillis
        val y = cal.get(Calendar.YEAR)
        val m = cal.get(Calendar.MONTH) + 1
        val d = cal.get(Calendar.DAY_OF_MONTH)
        return "%04d-%02d-%02d".format(y, m, d)
    }

    /**
     * Exact Gregorian calendar date -> Julian Day Number (valid across leap years & century boundaries).
     */
    fun toEpochDay(isoDate: String): Long {
        val parts = isoDate.split("-")
        require(parts.size == 3) { "Invalid ISO date: $isoDate" }
        var y = parts[0].toLong()
        var m = parts[1].toLong()
        val d = parts[2].toLong()
        if (m <= 2) {
            y -= 1
            m += 12
        }
        val a = y / 100
        val b = 2 - a + a / 4
        return (365.25 * (y + 4716)).toLong() + (30.6001 * (m + 1)).toLong() + d + b - 1524
    }

    fun daysBetween(earlierIso: String, laterIso: String): Long =
        toEpochDay(laterIso) - toEpochDay(earlierIso)

    fun recordDailyCompletion(
        lastCompletedIso: String?,
        currentStreak: Int,
        streakFreezes: Int,
        todayIso: String
    ): StreakResult {
        if (lastCompletedIso.isNullOrBlank()) {
            return StreakResult(
                newStreak = 1,
                freezesRemaining = streakFreezes,
                usedFreeze = false,
                lastCompletedDate = todayIso
            )
        }
        val gap = daysBetween(lastCompletedIso, todayIso)
        return when {
            gap <= 0L -> StreakResult(
                newStreak = currentStreak.coerceAtLeast(1),
                freezesRemaining = streakFreezes,
                usedFreeze = false,
                lastCompletedDate = lastCompletedIso
            )
            gap == 1L -> StreakResult(
                newStreak = currentStreak + 1,
                freezesRemaining = streakFreezes,
                usedFreeze = false,
                lastCompletedDate = todayIso
            )
            gap == 2L && streakFreezes > 0 -> StreakResult(
                newStreak = currentStreak + 1,
                freezesRemaining = streakFreezes - 1,
                usedFreeze = true,
                lastCompletedDate = todayIso
            )
            else -> StreakResult(
                newStreak = 1,
                freezesRemaining = streakFreezes,
                usedFreeze = false,
                lastCompletedDate = todayIso
            )
        }
    }
}
