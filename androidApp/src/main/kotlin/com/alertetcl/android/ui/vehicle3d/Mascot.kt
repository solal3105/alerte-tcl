package com.alertetcl.android.ui.vehicle3d

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.MascotMood
import com.alertetcl.shared.vehicle3d.MascotVehicle

/**
 * La mascotte sur un écran qui n'a rien à montrer, et là seulement (DESIGN.md, « Mascotte »). Elle paraît dès qu'elle est
 * prête. Décorative : le texte dessous dit ce qui se passe (parité iOS Mascot).
 */
@Composable
internal fun Mascot(mood: MascotMood) = key(mood) {
    val isStill = rememberReducedMotion()
    val canvas = rememberVehicleCanvas(VehicleModel.TRAM) { MascotVehicle(it, mood, isStill) }
    val opacity by animateFloatAsState(if (canvas.isShown) 1f else 0f, label = "mascotte")
    PlacedVehicle(canvas, VehicleDrawing.Place.EMPTY_SCREEN, Modifier.alpha(opacity))
}

/** Une recherche qui ne donne rien : la mascotte cherche encore, et [text] le dit. */
@Composable
fun NothingFound(text: String) {
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        Mascot(MascotMood.SEARCHING)
        Text(text, fontSize = 15.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
