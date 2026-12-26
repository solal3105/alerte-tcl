package com.alertetcl.android.ui.vehicle3d

import android.graphics.Bitmap
import android.util.LruCache
import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MiniatureOrders
import com.alertetcl.shared.design.MiniaturePicture

/**
 * Les miniatures de la carte (`MapMiniature`) : le moteur 3D les peint une par une, quand la carte les demande, sans jamais
 * faire attendre l'interface. Elle les déplace ensuite comme n'importe quel repère. Parité iOS MiniatureStore.
 */
internal class MiniatureStore {
    /** Les images déjà peintes, jusqu'à une soixantaine de mégaoctets. */
    private val images = object : LruCache<MiniaturePicture, Bitmap>(60_000_000) {
        override fun sizeOf(key: MiniaturePicture, value: Bitmap) = value.byteCount
    }
    private var orders = MiniatureOrders()
    private var painter: StillPainter? = null

    /** Quand la carte montrait les rues pour la dernière fois, en secondes ; nul si les modèles ont rendu leur mémoire. */
    private var lastNeeded: Double? = null

    /** Un passage de la carte sur ses véhicules : [show] demande leurs images, puis celles qui manquent se peignent. */
    fun pass(show: () -> Unit) {
        orders.renew()
        show()
        paint()
    }

    /**
     * Cette image, ou rien tant qu'elle n'est pas peinte.
     *
     * @param gap de combien se trompe celle qu'on montre en attendant ; rien si on n'en montre aucune.
     */
    fun image(picture: MiniaturePicture, gap: Double?): Bitmap? {
        images[picture]?.let { return it }
        orders.ask(picture, gap)
        return null
    }

    private fun paint() {
        val orders = orders
        while (true) {
            val picture = orders.next() ?: return
            val painter = painter ?: StillPainter().also { painter = it }
            painter.paint(picture.model, { vehicle, renderer -> renderer.picture(vehicle.miniature(picture), picture.pixels, picture.pixels) }) { image ->
                if (image != null) images.put(picture, image)
                orders.finish(picture, isPainted = image != null)
                paint()
            }
        }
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
        orders = MiniatureOrders()
        painter?.close()
        painter = null
    }
}
