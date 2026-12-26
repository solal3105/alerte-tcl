package com.alertetcl.android.ui.vehicle3d

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import com.alertetcl.android.ui.gl.GlWindow
import com.alertetcl.shared.vehicle3d.LiveVehicle
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.StageLight

/**
 * La scène d'un véhicule en 3D : un fil à elle charge le modèle, l'anime et le peint au rythme de l'écran, sans jamais
 * faire attendre l'interface. Si le téléphone n'y arrive pas, rien ne s'affiche et le dessin fixe reste en place.
 *
 * @param open prépare le véhicule ; appelé sur le fil de la scène, comme [onFailure].
 */
internal class VehicleStage<V : LiveVehicle>(
    private val surface: SurfaceTexture,
    private var light: StageLight,
    private val open: () -> Pair<Model3D, V>?,
    private val onFailure: () -> Unit,
) {
    private val thread = HandlerThread("vehicule-3d").apply { start() }
    private val handler = Handler(thread.looper)
    private var window: GlWindow? = null
    private var renderer: VehicleRenderer? = null
    private var vehicle: V? = null
    private var isRunning = false
    private var lastFrame = 0L
    private val pace = Pace()

    private val tick = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (!isRunning) return
            Choreographer.getInstance().postFrameCallback(this)
            // Un écran à 120 images par seconde en reçoit une sur deux
            if (now - lastFrame < SHORTEST_FRAME) return
            attempt { draw(now / 1e9) }
            lastFrame = now
        }
    }

    init {
        handler.post {
            attempt {
                val (model, live) = checkNotNull(open()) { "Son modèle manque" }
                window = GlWindow(surface)
                renderer = VehicleRenderer(model, live.mouthIndices)
                vehicle = live
            }
        }
    }

    /** Un geste du doigt, ou ce que l'écran demande au véhicule. */
    fun act(action: (V) -> Unit) {
        handler.post { vehicle?.let(action) }
    }

    fun setLight(light: StageLight) {
        handler.post { this.light = light }
    }

    fun setRunning(isRunning: Boolean) {
        handler.post {
            if (isRunning == this.isRunning) return@post
            this.isRunning = isRunning
            pace.restart()
            if (isRunning) Choreographer.getInstance().postFrameCallback(tick)
        }
    }

    /** Arrête tout et rend la mémoire de la carte graphique ; la scène ne resservira pas. */
    fun close() {
        handler.post {
            isRunning = false
            stop()
            surface.release()
            thread.quitSafely()
        }
    }

    private fun draw(now: Double) {
        val window = window ?: return
        val vehicle = vehicle ?: return
        renderer?.draw(vehicle.frame(now, light, window.width, window.height), window.width, window.height)
        window.show()
        if (pace.isTooSlow(now)) surface.setDefaultBufferSize(window.width * 7 / 10, window.height * 7 / 10)
    }

    private fun attempt(action: () -> Unit) {
        runCatching(action).onFailure { error ->
            Log.w("VehicleStage", "Le véhicule en 3D ne peut pas s'afficher", error)
            stop()
            onFailure()
        }
    }

    private fun stop() {
        vehicle = null
        renderer = null
        window?.close()
        window = null
    }

    private companion object {
        const val SHORTEST_FRAME = 10_000_000L
    }
}

/**
 * Mesure si le téléphone suit. S'il est trop lent, l'image se peint avec moins de points, deux fois au plus : un peu plus
 * douce vaut mieux que saccadée.
 */
private class Pace {
    private var images = 0
    private var since = 0.0
    private var reductions = 0

    fun isTooSlow(now: Double): Boolean {
        if (reductions == 2) return false
        if (++images == WARM_UP) since = now
        if (images < WARM_UP + MEASURED) return false
        val isSlow = (now - since) / MEASURED > SLOW
        restart()
        if (isSlow) reductions++
        return isSlow
    }

    /** Une pause ne compte pas : la mesure repart de zéro. */
    fun restart() {
        images = 0
    }

    private companion object {
        /** Les premières images attendent encore que la carte graphique soit prête. */
        const val WARM_UP = 15
        const val MEASURED = 30

        /** Moins de quarante images par seconde. */
        const val SLOW = 0.025
    }
}
