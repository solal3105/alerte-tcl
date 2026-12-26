package com.alertetcl.android.ui.film

import android.content.res.AssetFileDescriptor
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.Surface
import com.alertetcl.android.ui.gl.GlWindow
import com.alertetcl.android.ui.gl.SurfaceStage
import com.alertetcl.android.ui.gl.glCorners
import com.alertetcl.android.ui.gl.glDrawCorners
import com.alertetcl.android.ui.gl.glNew
import com.alertetcl.android.ui.gl.glProgram

/**
 * Lit la vidéo d'un film sur une surface transparente, depuis un fil à elle. Android ne sait pas lire une vidéo transparente :
 * celle-ci porte l'image en haut, sur fond noir, et son opacité en bas, en gris ; la carte graphique les réunit. Si le
 * téléphone n'y arrive pas, rien ne s'affiche et l'image fixe reste en place.
 *
 * @param loopsFrom d'où il repart quand il recommence, en secondes.
 * @param open ouvre la vidéo.
 * @param onEnd appelé sur le fil du film quand il est fini ; nul : il recommence.
 */
internal class FilmStage(
    private val surface: SurfaceTexture, private val loopsFrom: Double, private val open: () -> AssetFileDescriptor, private val onEnd: (() -> Unit)?,
) : SurfaceStage {
    private val thread = HandlerThread("film").apply { start() }
    private val handler = Handler(thread.looper)
    private var window: GlWindow? = null
    private var painter: FilmPainter? = null
    private var player: MediaPlayer? = null
    private var isRunning = false

    init {
        handler.post { attempt(::start) }
    }

    private fun start() {
        window = GlWindow(surface)
        val painter = FilmPainter { attempt(::draw) }.also { painter = it }
        val player = MediaPlayer().also { player = it }
        open().use { player.setDataSource(it) }
        val input = Surface(painter.film)
        player.setSurface(input)
        input.release()
        player.isLooping = onEnd == null && loopsFrom == 0.0
        player.setOnCompletionListener { onEnd?.invoke() ?: attempt(::startAgain) }
        player.prepare()
    }

    private fun startAgain() {
        seek(loopsFrom)
        player?.start()
    }

    /** On le touche : s'il n'est pas déjà occupé, il réagit, à partir de cet instant du film, en secondes. */
    fun touch(answersFrom: Double) {
        handler.post { attempt { if ((player?.currentPosition ?: 0) >= loopsFrom * 1000) seek(answersFrom) } }
    }

    private fun seek(moment: Double) {
        player?.seekTo((moment * 1000).toLong(), MediaPlayer.SEEK_CLOSEST)
    }

    /** Il commence, ou reprend où il en était. */
    override fun setRunning(isRunning: Boolean) {
        handler.post {
            if (isRunning == this.isRunning) return@post
            this.isRunning = isRunning
            attempt { if (isRunning) player?.start() else player?.pause() }
        }
    }

    private fun draw() {
        val window = window ?: return
        painter?.draw(window.width, window.height)
        window.show()
    }

    override fun close() {
        handler.post {
            stop()
            surface.release()
            thread.quitSafely()
        }
    }

    private fun attempt(action: () -> Unit) {
        runCatching(action).onFailure { error ->
            Log.w("FilmStage", "Le film ne peut pas se lire", error)
            stop()
        }
    }

    private fun stop() {
        player?.release()
        player = null
        painter?.film?.release()
        painter = null
        window?.close()
        window = null
    }
}

/** Réunit l'image et son opacité. @param onImage appelé, sur le fil qui crée le peintre, quand la vidéo donne une image. */
private class FilmPainter(onImage: () -> Unit) {
    private val texture = glNew(::glGenTextures)
    private val corners = glCorners()
    private val placement = FloatArray(16)

    /** Où la vidéo arrive. */
    val film = SurfaceTexture(texture).apply { setOnFrameAvailableListener({ onImage() }, Handler(checkNotNull(Looper.myLooper()))) }
    private val program = glProgram(VERTEX, FRAGMENT)
    private val placementSlot = glGetUniformLocation(program, "placement")

    fun draw(width: Int, height: Int) {
        film.updateTexImage()
        film.getTransformMatrix(placement)
        glViewport(0, 0, width, height)
        glUseProgram(program)
        glBindTexture(GL_TEXTURE_EXTERNAL_OES, texture)
        glUniformMatrix4fv(placementSlot, 1, false, placement, 0)
        glDrawCorners(corners)
    }

    private companion object {
        const val VERTEX = """#version 300 es
            layout(location=0) in vec2 corner;
            uniform mat4 placement;
            out vec2 color, opacity;
            void main() {
                gl_Position = vec4(corner * 2. - 1., 0., 1.);
                color = (placement * vec4(corner.x, (corner.y + 1.) * .5, 0., 1.)).xy;
                opacity = (placement * vec4(corner.x, corner.y * .5, 0., 1.)).xy;
            }"""
        const val FRAGMENT = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision highp float;
            uniform samplerExternalOES film;
            in vec2 color, opacity;
            out vec4 pixel;
            void main() {
                float alpha = texture(film, opacity).g;
                pixel = vec4(min(texture(film, color).rgb, alpha), alpha);
            }"""
    }
}
