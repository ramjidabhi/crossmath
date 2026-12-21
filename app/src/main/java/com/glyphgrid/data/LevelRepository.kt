package com.glyphgrid.data

import android.content.Context
import android.util.LruCache
import com.glyphgrid.engine.EndlessGenerator
import com.glyphgrid.engine.LevelIndexPack
import com.glyphgrid.engine.PuzzleJsonParser
import com.glyphgrid.engine.PuzzleSpec

/**
 * Low-RAM asset loader:
 *  - Loads levels_index.json once (~136 KB) for instant cold start.
 *  - Lazy-loads individual world JSON files (max 2 cached in LruCache) so 1 GB RAM devices
 *    never hold all 1,050 level graphs in memory at once.
 *  - Seamlessly delegates levels > 1,050 to the deterministic EndlessGenerator.
 */
class LevelRepository(private val context: Context) {

    @Volatile
    private var cachedIndex: LevelIndexPack? = null

    private val worldCache = object : LruCache<Int, Map<Int, PuzzleSpec>>(2) {}

    @Synchronized
    fun getIndex(): LevelIndexPack {
        cachedIndex?.let { return it }
        val json = context.assets.open("levels_index.json").bufferedReader().use { it.readText() }
        val parsed = PuzzleJsonParser.parseIndexPack(json)
        cachedIndex = parsed
        return parsed
    }

    fun getLevel(levelId: Int): PuzzleSpec {
        val idx = getIndex()
        if (levelId > idx.totalLevels) {
            return EndlessGenerator.generateEndlessStage(levelId - idx.totalLevels, 0x5E3779B97F4A7C15L)
        }
        val entry = idx.levels.firstOrNull { it.levelId == levelId }
            ?: return EndlessGenerator.generateEndlessStage(levelId, 0x5E3779B97F4A7C15L)

        val worldMap = getWorldLevels(entry.worldId)
        return worldMap[levelId] ?: throw IllegalStateException("Missing level $levelId in world ${entry.worldId}")
    }

    private fun getWorldLevels(worldId: Int): Map<Int, PuzzleSpec> {
        worldCache.get(worldId)?.let { return it }
        val filename = "worlds/world_%02d.json".format(worldId)
        val json = context.assets.open(filename).bufferedReader().use { it.readText() }
        val list = PuzzleJsonParser.parseWorldLevels(json)
        val map = list.associateBy { it.levelId }
        worldCache.put(worldId, map)
        return map
    }
}
