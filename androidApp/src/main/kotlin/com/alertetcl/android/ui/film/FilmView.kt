package com.alertetcl.android.ui.film

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import androidx.annotation.DrawableRes
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.alertetcl.android.R
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.shared.design.Film

/**
 * Un petit film de la mascotte ([Film]) : son image fixe, qui s'anime quand c'est son tour. Le téléphone lit la vidéo de son
 * côté : l'application ne calcule rien, et ce qu'elle fait au même moment ne la saccade pas. L'image reste fixe quand les
 * animations sont réduites et hors de l'écran. Décoratif (parité iOS FilmView).
 *
 * @param onEnd appelé quand le film est fini ; sans lui, le film recommence.
 */
@Composable
internal fun FilmView(film: Film, modifier: Modifier = Modifier, isPlaying: Boolean = true, onEnd: (() -> Unit)? = null) {
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val isMoving = isPlaying && state.isAtLeast(Lifecycle.State.STARTED) && !rememberReducedMotion()
    var isShown by remember(film, isMoving) { mutableStateOf(false) }
    Box(modifier.sizeIn(maxWidth = film.width.dp, maxHeight = film.height.dp).aspectRatio((film.width / film.height).toFloat())) {
        Image(painterResource(film.files.still), contentDescription = null, Modifier.fillMaxSize().alpha(if (isShown) 0f else 1f))
        if (isMoving) key(film) { FilmScreen(film, onShown = { isShown = true }, onEnd) }
    }
}

@Composable
private fun FilmScreen(film: Film, onShown: () -> Unit, onEnd: (() -> Unit)?) {
    val shown by rememberUpdatedState(onShown)
    val ended by rememberUpdatedState(onEnd)
    AndroidView(
        factory = { context ->
            TextureView(context).apply {
                isOpaque = false
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    private val interfaceThread = Handler(Looper.getMainLooper())
                    private var stage: FilmStage? = null

                    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                        val finish = { interfaceThread.post { ended?.invoke() }; Unit }
                        stage = FilmStage(surface, { context.resources.openRawResourceFd(film.files.movie) }, finish.takeIf { ended != null })
                    }

                    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = shown()

                    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit

                    /** Le film rend lui-même la surface, une fois arrêté. */
                    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                        stage?.close()
                        stage = null
                        return false
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

/** L'image fixe et la vidéo d'un film, chacune avec sa version sombre (drawable-night, raw-night). */
private class FilmFiles(@param:DrawableRes val still: Int, @param:RawRes val movie: Int)

private val Film.files: FilmFiles
    get() = when (this) {
        Film.PARKING -> FilmFiles(R.drawable.film_parking, R.raw.film_parking)
        Film.BIKE -> FilmFiles(R.drawable.film_velos, R.raw.film_velos)
        Film.SCOOTER -> FilmFiles(R.drawable.film_deuxroues, R.raw.film_deuxroues)
        Film.ROADWORKS -> FilmFiles(R.drawable.film_travaux, R.raw.film_travaux)
        Film.BELL -> FilmFiles(R.drawable.film_cloche, R.raw.film_cloche)
        Film.SEARCHING -> FilmFiles(R.drawable.film_recherche, R.raw.film_recherche)
        Film.LOST -> FilmFiles(R.drawable.film_panne, R.raw.film_panne)
        Film.ASLEEP -> FilmFiles(R.drawable.film_nuit, R.raw.film_nuit)
    }
