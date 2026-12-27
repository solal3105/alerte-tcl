package com.alertetcl.android.ui.vehicle3d

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.alertetcl.android.ui.components.VehicleIllustration
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.android.ui.gl.StageSurface
import com.alertetcl.android.ui.gl.StageSurfaceView
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.LiveVehicle
import com.alertetcl.shared.vehicle3d.StageLight

/**
 * Le véhicule d'une fiche : son dessin d'abord puis, dès qu'il est prêt, le même en 3D exactement à sa place. Il salue,
 * tourne sous le doigt et réagit quand on le touche ; sa girouette porte la [line] et la [destination]. Décoratif : le
 * texte de la fiche dit la même chose (parité iOS LiveVehicleView).
 */
@Composable
fun LiveVehicleView(model: VehicleModel, line: String, destination: String?, modifier: Modifier = Modifier) {
    val place = VehicleDrawing.Place.SHEET
    val light by rememberUpdatedState(if (isSystemInDarkTheme()) StageLight.NIGHT else StageLight.DAY)
    val isStill = rememberReducedMotion()
    val screenWidth = LocalWindowInfo.current.containerSize.width.toDouble()
    val surface = remember {
        StageSurface { canvas ->
            val pace = Pace()
            VehicleStage(canvas, model.key, imagesPerSecond = 60, { LiveVehicle(it, line, destination, isStill) }) { vehicle, renderer, window, now ->
                vehicle.frame(now, light, window.width, window.height)?.let {
                    renderer.draw(it)
                    window.show()
                }
                if (pace.isTooSlow(now)) canvas.setDefaultBufferSize(window.width * 7 / 10, window.height * 7 / 10)
            }
        }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(place.height.dp)
            .draggable(
                rememberDraggableState { step -> surface.stage?.act { it.drag(step / screenWidth) } }, Orientation.Horizontal,
                onDragStopped = { speed -> surface.stage?.act { it.letGo(speed / screenWidth) } }
            )
            .pointerInput(surface) { detectTapGestures { surface.stage?.act { it.touch() } } },
        contentAlignment = Alignment.BottomCenter
    ) {
        VehicleIllustration(model, place, Modifier.alpha(if (surface.isShown) 0f else 1f))
        // La toile prend toute la largeur et dépasse vers le haut, pour qu'il puisse sauter
        StageSurfaceView(
            surface,
            Modifier
                .offset(y = (VehicleDrawing.GROUND * place.scale).dp)
                .wrapContentHeight(Alignment.Bottom, unbounded = true)
                .height((VehicleDrawing.LIVE_HEIGHT * place.scale).dp)
                .fillMaxWidth()
        )
    }
}

/**
 * Mesure si le téléphone suit. S'il est trop lent, l'image se peint avec moins de points, deux fois au plus : un peu plus
 * douce vaut mieux que saccadée.
 */
private class Pace {
    private var images = 0
    private var since = 0.0
    private var last = 0.0
    private var reductions = 0

    fun isTooSlow(now: Double): Boolean {
        if (reductions == 2) return false
        // Une pause ne compte pas : la mesure repart de zéro
        if (now - last > PAUSE) images = 0
        last = now
        if (++images == WARM_UP) since = now
        if (images < WARM_UP + MEASURED) return false
        val isSlow = (now - since) / MEASURED > SLOW
        images = 0
        if (isSlow) reductions++
        return isSlow
    }

    private companion object {
        /** Les premières images attendent encore que la carte graphique soit prête. */
        const val WARM_UP = 15
        const val MEASURED = 30

        /** Moins de quarante images par seconde. */
        const val SLOW = 0.025

        /** Une seconde entre deux images : l'application n'était plus à l'écran. */
        const val PAUSE = 1.0
    }
}
