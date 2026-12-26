package com.alertetcl.android.ui.vehicle3d

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.util.LruCache
import com.alertetcl.android.ui.gl.GlWindow
import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.Miniature
import com.alertetcl.shared.vehicle3d.Model3D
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
    private val interfaceThread = Handler(Looper.getMainLooper())
    private var painter: MiniaturePainter? = null

    /** Quand la carte montrait les rues pour la dernière fois, en secondes ; nul si les modèles ont rendu leur mémoire. */
    private var lastNeeded: Double? = null

    /** Cette image, ou rien tant qu'elle n'est pas peinte. */
    fun picture(key: Key): Bitmap? {
        pictures[key]?.let { return it }
        if (expected.add(key)) {
            val painter = painter ?: MiniaturePainter().also { painter = it }
            painter.paint(key) { picture ->
                interfaceThread.post {
                    pictures.put(key, picture)
                    expected -= key
                }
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

/** Peint sur un fil à lui, sans rien montrer ; chaque modèle n'y est chargé qu'une fois. */
private class MiniaturePainter {
    private val thread = HandlerThread("miniatures").apply { start() }
    private val handler = Handler(thread.looper)
    private var window: GlWindow? = null
    private val programs by lazy { VehicleRenderer.Programs() }
    private val easels = mutableMapOf<VehicleModel, Pair<Miniature, VehicleRenderer>>()

    /** @param onPainted appelé sur le fil du peintre ; jamais, si le téléphone n'y arrive pas. */
    fun paint(key: MiniatureStore.Key, onPainted: (Bitmap) -> Unit) {
        handler.post {
            runCatching {
                window = window ?: GlWindow(null)
                val (miniature, renderer) = easels.getOrPut(key.model) { easel(key.model) }
                onPainted(renderer.picture(miniature.frame(key.direction, key.light, key.pixels), key.pixels))
            }.onFailure { Log.w("MiniatureStore", "La miniature ${key.model.key} ne se peint pas", it) }
        }
    }

    fun close() {
        handler.removeCallbacksAndMessages(null)
        handler.post {
            window?.close()
            thread.quitSafely()
        }
    }

    private fun easel(model: VehicleModel): Pair<Miniature, VehicleRenderer> {
        val file = checkNotNull(Model3D.load(model.key)) { "Son modèle manque" }
        val miniature = Miniature(file)
        return miniature to VehicleRenderer(file, miniature.mouthIndices, programs)
    }
}
