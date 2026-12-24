package com.alertetcl.android.ui.vehicle3d

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalWindowInfo
import com.alertetcl.android.ui.components.VehicleIllustration
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.SheetVehicle

/**
 * Le véhicule d'une fiche : son dessin d'abord puis, dès qu'il est prêt, le même en 3D exactement à sa place. Il salue,
 * tourne sous le doigt et réagit quand on le touche ; sa girouette porte la [line] et la [destination]. Décoratif : le
 * texte de la fiche dit la même chose (parité iOS LiveVehicleView).
 */
@Composable
fun LiveVehicleView(model: VehicleModel, line: String, destination: String?, modifier: Modifier = Modifier) {
    val place = VehicleDrawing.Place.SHEET
    val isStill = rememberReducedMotion()
    val screenWidth = LocalWindowInfo.current.containerSize.width.toDouble()
    val canvas = rememberVehicleCanvas(model) { SheetVehicle(it, line, destination, isStill) }
    PlacedVehicle(
        canvas, place,
        modifier.draggable(
            rememberDraggableState { step -> canvas.act { it.drag(step / screenWidth) } }, Orientation.Horizontal,
            onDragStopped = { speed -> canvas.act { it.letGo(speed / screenWidth) } }
        )
    ) { VehicleIllustration(model, place, Modifier.alpha(if (canvas.isShown) 0f else 1f)) }
}
