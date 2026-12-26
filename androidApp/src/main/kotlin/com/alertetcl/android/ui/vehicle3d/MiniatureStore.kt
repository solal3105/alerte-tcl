package com.alertetcl.android.ui.vehicle3d

import android.graphics.Bitmap
import android.util.LruCache
import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.StageLight

/**
 * Les miniatures de la carte (`MapMiniature`) : le moteur 3D les peint une par une, quand la carte les demande, sans jamais
 * faire attendre l'interface. Elle les déplace ensuite comme n'importe quel repère. Parité iOS MiniatureStore.
 */
internal class MiniatureStore {
    /** Un modèle tourné vers une direction, dans une image de [pixels] points de côté. */
    data class Key(val model: VehicleModel, val direction: Int, val light: StageLight, val pixels: Int)

    /** Les images déjà peintes, jusqu'à une quarantaine de mégaoctets. */
    private val pictures = object : LruCache<Key, Bitmap>(40_000_000) {
        override fun sizeOf(key: Key, value: Bitmap) = value.byteCount
    }
    private val expected = mutableSetOf<Key>()
    private var painter: StillPainter? = null

    /** Quand la carte montrait les rues pour la dernière fois, en secondes ; nul si les modèles ont rendu leur mémoire. */
    private var lastNeeded: Double? = null

    /** Cette image, ou rien tant qu'elle n'est pas peinte. */
    fun picture(key: Key): Bitmap? {
        pictures[key]?.let { return it }
        if (expected.add(key)) {
            val painter = painter ?: StillPainter().also { painter = it }
            painter.paint(key.model, { vehicle, renderer -> renderer.picture(vehicle.miniature(key.direction, key.light, key.pixels), key.pixels, key.pixels) }) { picture ->
                if (picture == null) return@paint
                pictures.put(key, picture)
                expected -= key
            }
        }
        return null
    }

    /**
     * À chaque image de la carte : un moment après qu'elle a quitté les rues ([MapMiniature.KEPT_FOR]), les modèles rendent
     * leur mémoire.
     */
    fun tick(now: Double, showsStreets: Boolean) {
        if (showsStreets) lastNeeded = now
        else if (lastNeeded?.let { now - it > MapMiniature.KEPT_FOR } == true) rest()
    }

    /** La carte n'est plus à l'écran : les modèles rendent leur mémoire. */
    fun rest() {
        lastNeeded = null
        expected.clear()
        painter?.close()
        painter = null
    }
}
