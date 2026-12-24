package com.alertetcl.android.ui.vehicle3d

import android.graphics.SurfaceTexture
import android.view.TextureView
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.LiveVehicle
import com.alertetcl.shared.vehicle3d.Model3D
import com.alertetcl.shared.vehicle3d.StageLight

/** La toile transparente où un véhicule se peint en 3D tant que l'application est à l'écran, au thème du téléphone. */
@Composable
internal fun VehicleCanvas(state: VehicleCanvasState<*>, modifier: Modifier = Modifier) {
    val light = if (isSystemInDarkTheme()) StageLight.NIGHT else StageLight.DAY
    SideEffect { state.setLight(light) }
    LifecycleStartEffect(state) {
        state.setRunning(true)
        onStopOrDispose { state.setRunning(false) }
    }
    AndroidView(
        factory = { context ->
            TextureView(context).apply {
                isOpaque = false
                surfaceTextureListener = state
            }
        },
        modifier = modifier
    )
}

/**
 * Un véhicule en 3D posé à la [place] de son dessin, qui réagit quand on le touche. Sa toile prend toute la largeur et
 * dépasse vers le haut, pour qu'il puisse sauter.
 */
@Composable
internal fun PlacedVehicle(state: VehicleCanvasState<*>, place: VehicleDrawing.Place, modifier: Modifier = Modifier, drawing: @Composable () -> Unit = {}) {
    Box(
        modifier.fillMaxWidth().height(place.height.dp).pointerInput(state) { detectTapGestures { state.act { it.touch() } } },
        contentAlignment = Alignment.BottomCenter
    ) {
        drawing()
        VehicleCanvas(
            state,
            Modifier
                .offset(y = (VehicleDrawing.GROUND * place.scale).dp)
                .wrapContentHeight(Alignment.Bottom, unbounded = true)
                .height((VehicleDrawing.LIVE_HEIGHT * place.scale).dp)
                .fillMaxWidth()
        )
    }
}

/** @param prepare fait le véhicule à partir de son modèle, hors du fil de l'interface. */
@Composable
internal fun <V : LiveVehicle> rememberVehicleCanvas(model: VehicleModel, prepare: (Model3D) -> V): VehicleCanvasState<V> =
    remember { VehicleCanvasState { Model3D.load(model.key)?.let { it to prepare(it) } } }

/** Suit la surface d'une toile : une scène s'ouvre quand elle apparaît et se ferme avec elle. */
internal class VehicleCanvasState<V : LiveVehicle>(private val open: () -> Pair<Model3D, V>?) : TextureView.SurfaceTextureListener {
    private var light = StageLight.DAY
    private var isRunning = false
    private var stage: VehicleStage<V>? = null

    /** La 3D a peint sa première image. */
    var isShown by mutableStateOf(false)
        private set

    /** Ce téléphone ne sait pas dessiner la 3D. */
    var hasFailed by mutableStateOf(false)
        private set

    fun act(action: (V) -> Unit) {
        stage?.act(action)
    }

    fun setLight(light: StageLight) {
        this.light = light
        stage?.setLight(light)
    }

    fun setRunning(isRunning: Boolean) {
        this.isRunning = isRunning
        stage?.setRunning(isRunning)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        stage = VehicleStage(surface, light, open, onFailure = { hasFailed = true }).also { it.setRunning(isRunning) }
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
