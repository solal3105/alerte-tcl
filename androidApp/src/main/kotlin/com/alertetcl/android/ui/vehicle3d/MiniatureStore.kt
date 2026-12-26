package com.alertetcl.android.ui.vehicle3d

import android.graphics.Bitmap
import android.util.LruCache
import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MiniatureOrders
import com.alertetcl.shared.design.MiniaturePicture
import com.alertetcl.shared.design.MiniatureView

/**
 * Les miniatures de la carte (`MapMiniature`) : le moteur 3D les peint une par une, quand la carte les demande, sans jamais
 * faire attendre l'interface. Elle les déplace ensuite comme n'importe quel repère. Parité iOS MiniatureStore.
 */
internal class MiniatureStore {
    /** Les images déjà peintes, jusqu'à une soixantaine de mégaoctets : les dernières chassent les autres. */
    private val images = object : LruCache<MiniaturePicture, Bitmap>(60_000_000) {
        override fun sizeOf(key: MiniaturePicture, value: Bitmap) = value.byteCount
    }

    /** Les ébauches restent toutes : quand la carte tourne vite, les images qui défilent les chasseraient juste avant qu'elles servent. */
    private val roughOnes = HashMap<MiniaturePicture, Bitmap>()
    private var orders = MiniatureOrders { image(it) != null }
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
     * Ce que montre un véhicule qui voudrait [picture] et montrait [shown] : l'image la plus proche de [view] en attendant la bonne ;
     * rien s'il n'y en a aucune.
     */
    fun choose(picture: MiniaturePicture, view: MiniatureView, shown: MiniaturePicture?): MiniaturePicture? = orders.choose(view, picture, shown)

    /** Cette image, une fois peinte. */
    fun image(picture: MiniaturePicture): Bitmap? = if (picture.isRough) roughOnes[picture] else images[picture]

    private fun paint() {
        val orders = orders
        while (true) {
            val picture = orders.next() ?: return
            val painter = painter ?: StillPainter().also { painter = it }
            painter.paint(picture.model, { vehicle, renderer -> renderer.picture(vehicle.miniature(picture), picture.pixels, picture.pixels) }) { image ->
                if (image != null) if (picture.isRough) roughOnes[picture] = image else images.put(picture, image)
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
        orders = orders.afresh()
        roughOnes.clear()
        painter?.close()
        painter = null
    }
}
