package com.alertetcl.android.ui.vehicle3d

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.alertetcl.android.ui.components.VehicleIllustration
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.SheetVehicle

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
    val screenWidth = LocalWindowInfo.current.containerSize.width.toDouble()
    val canvas = rememberVehicleCanvas(model) { SheetVehicle(it, line, destination, isStill) }
    Box(
        modifier
            .fillMaxWidth()
            .height(place.height.dp)
            .pointerInput(canvas) { detectTapGestures { canvas.act { it.touch() } } }
            .draggable(
                rememberDraggableState { step -> canvas.act { it.drag(step / screenWidth) } }, Orientation.Horizontal,
                onDragStopped = { speed -> canvas.act { it.letGo(speed / screenWidth) } }
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        VehicleIllustration(model, place, Modifier.alpha(if (canvas.isShown) 0f else 1f))
        VehicleCanvas(
            canvas,
            Modifier
                .offset(y = (VehicleDrawing.GROUND * place.scale).dp)
                .wrapContentHeight(Alignment.Bottom, unbounded = true)
                .height((VehicleDrawing.LIVE_HEIGHT * place.scale).dp)
                .fillMaxWidth()
        )
    }
}
