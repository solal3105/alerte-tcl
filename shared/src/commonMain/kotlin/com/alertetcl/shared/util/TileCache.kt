package com.alertetcl.shared.util

import com.alertetcl.shared.geo.MapTile
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock

/** Ce qu'on a reçu carré par carré ([MapTile]), gardé une heure. */
class TileCache<T> {
    private class Kept<T>(val items: List<T>, val epochSeconds: Long)

    private val tiles = mutableMapOf<MapTile, Kept<T>>()
    private val mutex = Mutex()

    /** Ce que contiennent ceux de [shown] qu'on a gardés, et ceux qui manquent. */
    suspend fun read(shown: List<MapTile>): Pair<List<T>, List<MapTile>> = mutex.withLock {
        val oldest = Clock.System.now().epochSeconds - VALIDITY_SECONDS
        val (kept, missing) = shown.partition { tile -> (tiles[tile]?.epochSeconds ?: Long.MIN_VALUE) >= oldest }
        kept.flatMap { tiles.getValue(it).items } to missing
    }

    suspend fun keep(tile: MapTile, items: List<T>) = mutex.withLock {
        tiles[tile] = Kept(items, Clock.System.now().epochSeconds)
    }

    suspend fun clear() = mutex.withLock { tiles.clear() }

    private companion object {
        const val VALIDITY_SECONDS = 3600L
    }
}
