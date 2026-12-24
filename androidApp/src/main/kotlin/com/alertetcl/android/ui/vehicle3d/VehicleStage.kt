package com.alertetcl.android.ui.vehicle3d

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import com.alertetcl.shared.vehicle3d.LiveVehicle
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.StageLight

/**
 * La scène d'un véhicule en 3D : un fil à elle charge le modèle, l'anime et le peint au rythme de l'écran, sans jamais
 * faire attendre l'interface. Si le téléphone n'y arrive pas, rien ne s'affiche et le dessin fixe reste en place.
 *
 * @param open prépare le véhicule ; appelé sur le fil de la scène.
 */
internal class VehicleStage(private val surface: SurfaceTexture, private var light: StageLight, private val open: () -> Pair<Model3D, LiveVehicle>?) {
    private val thread = HandlerThread("vehicule-3d").apply { start() }
    private val handler = Handler(thread.looper)
    private var window: GlWindow? = null
    private var renderer: VehicleRenderer? = null
    private var vehicle: LiveVehicle? = null
    private var isRunning = false
    private var lastFrame = 0L
    private val pace = Pace()

    private val tick = object : Choreographer.FrameCallback {
        override fun doFrame(now: Long) {
            if (!isRunning) return
            Choreographer.getInstance().postFrameCallback(this)
            // Un écran à 120 images par seconde en reçoit une sur deux
            if (now - lastFrame < SHORTEST_FRAME) return
            val elapsed = if (lastFrame == 0L) 0.0 else (now - lastFrame) / 1e9
            lastFrame = now
            attempt { draw(minOf(elapsed, LONGEST_STEP)) }
        }
    }

    init {
        handler.post {
            attempt {
                val (model, live) = open() ?: return@attempt
                window = GlWindow(surface)
                renderer = VehicleRenderer(model, live.mouthIndices)
                vehicle = live
            }
        }
    }

    fun touch() = onStage { it.touch() }

    fun drag(share: Double) = onStage { it.drag(share) }

    fun letGo(speed: Double) = onStage { it.letGo(speed) }

    fun setLight(light: StageLight) {
        handler.post { this.light = light }
    }

    fun setRunning(isRunning: Boolean) {
        handler.post {
            if (isRunning == this.isRunning) return@post
            this.isRunning = isRunning
            lastFrame = 0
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

    private fun onStage(action: (LiveVehicle) -> Unit) {
        handler.post { vehicle?.let(action) }
    }

    private fun draw(elapsed: Double) {
        val window = window ?: return
        val vehicle = vehicle ?: return
        vehicle.advance(elapsed)
        renderer?.draw(vehicle.frame(light, window.width, window.height), window.width, window.height)
        window.show()
        if (pace.isTooSlow(elapsed)) surface.setDefaultBufferSize(window.width * 7 / 10, window.height * 7 / 10)
    }

    private fun attempt(action: () -> Unit) {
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

    private companion object {
        const val SHORTEST_FRAME = 10_000_000L

        /** Après une pause, le véhicule reprend où il en était au lieu de sauter. */
        const val LONGEST_STEP = 0.1
    }
}

/**
 * Mesure si le téléphone suit. S'il est trop lent, l'image se peint avec moins de points, deux fois au plus : un peu plus
 * douce vaut mieux que saccadée.
 */
private class Pace {
    private var images = 0
    private var total = 0.0
    private var reductions = 0

    fun isTooSlow(elapsed: Double): Boolean {
        if (reductions == 2 || ++images <= WARM_UP) return false
        total += elapsed
        if (images < WARM_UP + MEASURED) return false
        val isSlow = total / MEASURED > SLOW
        images = 0
        total = 0.0
        if (isSlow) reductions++
        return isSlow
    }

    private companion object {
        /** Les premières images attendent encore que la carte graphique soit prête. */
        const val WARM_UP = 15
        const val MEASURED = 30

        /** Moins de quarante images par seconde. */
        const val SLOW = 0.025
    }
}

/** Un contexte OpenGL ES 3 et la surface transparente où il montre son image. */
private class GlWindow(surface: SurfaceTexture) {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val context: EGLContext
    private val target: EGLSurface

    val width: Int get() = measure(EGL14.EGL_WIDTH)
    val height: Int get() = measure(EGL14.EGL_HEIGHT)

    init {
        check(EGL14.eglInitialize(display, IntArray(2), 0, IntArray(2), 1)) { "OpenGL ne démarre pas" }
        val wanted = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val found = IntArray(1)
        check(EGL14.eglChooseConfig(display, wanted, 0, configs, 0, 1, found, 0) && found[0] > 0) { "OpenGL ES 3 manque" }
        context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0
        )
        target = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, target, target, context)) { "La vue refuse OpenGL" }
    }

    fun show() = check(EGL14.eglSwapBuffers(display, target)) { "L'image ne passe pas à l'écran" }

    fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, target)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    private fun measure(side: Int) = IntArray(1).also { EGL14.eglQuerySurface(display, target, side, it, 0) }[0]
}
