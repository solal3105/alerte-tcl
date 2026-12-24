package com.alertetcl.android.ui.vehicle3d

import android.graphics.SurfaceTexture
import android.view.TextureView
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import com.alertetcl.android.ui.components.VehicleIllustration
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.LiveVehicle
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.StageLight

/**
 * Le véhicule d'une fiche : son dessin d'abord puis, dès qu'il est prêt, le même en 3D exactement à sa place. Il salue,
 * tourne sous le doigt et réagit quand on le touche ; sa girouette porte la [line] et la [destination]. La vue prend
 * toute la largeur et dépasse vers le haut, pour qu'il puisse sauter. Décoratif : le texte de la fiche dit la même chose
 * (parité iOS LiveVehicleView).
 */
@Composable
fun LiveVehicleView(model: VehicleModel, line: String, destination: String?, modifier: Modifier = Modifier) {
    val place = VehicleDrawing.Place.SHEET
    val isStill = rememberReducedMotion()
    val light = if (isSystemInDarkTheme()) StageLight.NIGHT else StageLight.DAY
    val screenWidth = LocalWindowInfo.current.containerSize.width.toDouble()
    val state = remember {
        LiveVehicleState(light) { Model3D.load(model.key)?.let { it to LiveVehicle(it, line, destination, isStill) } }
    }
    SideEffect { state.setLight(light) }
    LifecycleStartEffect(state) {
        state.setRunning(true)
        onStopOrDispose { state.setRunning(false) }
    }
    Box(
        modifier
            .fillMaxWidth()
            .height(place.height.dp)
            .pointerInput(state) { detectTapGestures { state.stage?.touch() } }
            .draggable(
                rememberDraggableState { state.stage?.drag(it / screenWidth) }, Orientation.Horizontal,
                onDragStopped = { speed -> state.stage?.letGo(speed / screenWidth) }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        VehicleIllustration(model, place, Modifier.alpha(if (state.isShown) 0f else 1f))
        AndroidView(
            factory = { context ->
                TextureView(context).apply {
                    isOpaque = false
                    surfaceTextureListener = state
                }
            },
            modifier = Modifier
                .offset(y = (VehicleDrawing.GROUND * place.scale).dp)
                .wrapContentHeight(Alignment.Bottom, unbounded = true)
                .height((VehicleDrawing.LIVE_HEIGHT * place.scale).dp)
                .fillMaxWidth()
        )
    }
}

/** Suit la surface de la vue : une scène s'ouvre quand elle apparaît et se ferme avec elle. */
private class LiveVehicleState(
    private var light: StageLight,
    private val open: () -> Pair<Model3D, LiveVehicle>?,
) : TextureView.SurfaceTextureListener {
    private var isRunning = false
    var stage: VehicleStage? = null
        private set

    /** La 3D a peint sa première image : elle remplace le dessin. */
    var isShown by mutableStateOf(false)
        private set

    fun setLight(light: StageLight) {
        this.light = light
        stage?.setLight(light)
    }

    fun setRunning(isRunning: Boolean) {
        this.isRunning = isRunning
        stage?.setRunning(isRunning)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        stage = VehicleStage(surface, light, open).also { it.setRunning(isRunning) }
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
