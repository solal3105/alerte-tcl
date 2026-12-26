package com.alertetcl.android.ui.gl

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect

/** Ce qui se peint sur une surface transparente depuis un fil à lui : un film, un véhicule en 3D. */
internal interface SurfaceStage {
    fun setRunning(isRunning: Boolean)

    /** Arrête tout et rend la surface ; la scène ne resservira pas. */
    fun close()
}

/**
 * Tient la scène d'une surface ([StageSurfaceView]) : elle s'ouvre quand la surface apparaît, tourne tant que l'application est
 * à l'écran, et se ferme avec elle.
 */
internal class StageSurface<S : SurfaceStage>(private val open: (SurfaceTexture) -> S) : TextureView.SurfaceTextureListener {
    private var isRunning = false
    var stage: S? = null
        private set

    /** Sa première image est à l'écran. */
    var isShown by mutableStateOf(false)
        private set

    fun setRunning(isRunning: Boolean) {
        this.isRunning = isRunning
        stage?.setRunning(isRunning)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        stage = open(surface).also { it.setRunning(isRunning) }
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        isShown = true
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

    /** La scène rend elle-même la surface, une fois sa dernière image peinte. */
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        stage?.close()
        stage = null
        isShown = false
        return false
    }
}

@Composable
internal fun StageSurfaceView(surface: StageSurface<*>, modifier: Modifier = Modifier) {
    LifecycleStartEffect(surface) {
        surface.setRunning(true)
        onStopOrDispose { surface.setRunning(false) }
    }
    AndroidView(
        factory = { context ->
            TextureView(context).apply {
                isOpaque = false
                surfaceTextureListener = surface
            }
        },
        modifier = modifier
    )
}
