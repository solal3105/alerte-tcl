package com.alertetcl.android.ui.vehicle3d

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import com.alertetcl.android.ui.gl.GlWindow
import com.alertetcl.android.ui.gl.SurfaceStage
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.Performer

/**
 * La scène d'un véhicule en 3D : un fil à elle charge le modèle, l'anime et le peint au rythme de l'écran, sans jamais
 * faire attendre l'interface. Si le téléphone n'y arrive pas, rien ne s'affiche et ce que l'interface montrait en attendant reste
 * en place. Parité iOS VehicleStage.
 *
 * @param surface où il se montre, ou nulle part : c'est alors [paint] qui fait quelque chose de son image.
 * @param file le nom de son modèle.
 * @param imagesPerSecond la cadence à ne guère dépasser, quand l'écran va plus vite.
 * @param prepare fait le véhicule à partir de son modèle ; appelé, comme [paint], sur le fil de la scène.
 * @param paint le peint tel qu'il est à l'instant donné ([now]).
 */
internal class VehicleStage<Cast : Performer>(
    private val surface: SurfaceTexture?, file: String, imagesPerSecond: Int, prepare: (Model3D) -> Cast,
    private val paint: (Cast, VehicleRenderer, GlWindow, Double) -> Unit
) : SurfaceStage {
    /** En nanosecondes. Un écran à 120 images par seconde en reçoit ainsi une sur deux quand on en veut 60. */
    private val shortestFrame = 600_000_000L / imagesPerSecond
    private val thread = HandlerThread("vehicule-3d").apply { start() }
    private val handler = Handler(thread.looper)
    private var window: GlWindow? = null
    private var renderer: VehicleRenderer? = null
    private var vehicle: Cast? = null
    private var isRunning = false
    private var lastFrame = 0L

    private val tick = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (!isRunning) return
            Choreographer.getInstance().postFrameCallback(this)
            if (now - lastFrame < shortestFrame) return
            attempt { paint(vehicle ?: return, renderer ?: return, window ?: return, now / 1e9) }
            lastFrame = now
        }
    }

    init {
        handler.post {
            attempt {
                val model = checkNotNull(Model3D.load(file)) { "Son modèle manque" }
                val cast = prepare(model)
                window = GlWindow(surface)
                renderer = VehicleRenderer(model, cast.mouthIndices)
                vehicle = cast
            }
        }
    }

    /** Un geste du doigt, ou ce que l'écran demande au véhicule. */
    fun act(action: (Cast) -> Unit) {
        handler.post { vehicle?.let(action) }
    }

    override fun setRunning(isRunning: Boolean) {
        handler.post {
            if (isRunning == this.isRunning) return@post
            this.isRunning = isRunning
            if (isRunning) Choreographer.getInstance().postFrameCallback(tick)
        }
    }

    override fun close() {
        handler.post {
            isRunning = false
            stop()
            surface?.release()
            thread.quitSafely()
        }
    }

    private inline fun attempt(action: () -> Unit) {
        runCatching(action).onFailure { error ->
            Log.w("VehicleStage", "Le véhicule en 3D ne peut pas s'afficher", error)
            stop()
        }
    }

    private fun stop() {
        vehicle = null
        renderer = null
        window?.close()
        window = null
    }

    companion object {
        /** L'instant présent, en secondes, à l'horloge des scènes. */
        fun now(): Double = System.nanoTime() / 1e9
    }
}
