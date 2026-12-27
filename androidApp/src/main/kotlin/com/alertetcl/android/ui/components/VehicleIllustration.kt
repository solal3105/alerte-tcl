package com.alertetcl.android.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.alertetcl.android.R
import com.alertetcl.shared.design.ApproachTrack
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.VehicleModel

/**
 * Le dessin d'un véhicule, de trois quarts : celui qui roule vraiment à Lyon ([VehicleModel]), fenêtres allumées
 * dans le thème sombre. Décoratif : le texte à côté dit la même chose (parité iOS VehicleIllustration).
 *
 * @param isWorried sa ligne est perturbée et il en a l'air embêté. Dessiné pour la page d'une ligne seulement.
 */
@Composable
fun VehicleIllustration(model: VehicleModel, place: VehicleDrawing.Place, modifier: Modifier = Modifier, isWorried: Boolean = false) {
    val scale = place.scale(model)
    Box(modifier.size(place.width.dp, place.height(model).dp), contentAlignment = Alignment.BottomCenter) {
        Image(
            bitmap = ImageBitmap.imageResource(model.drawings.run { if (isWorried) worried else if (place.isLarge) large else small }),
            contentDescription = null,
            filterQuality = FilterQuality.High,
            modifier = Modifier
                .offset(y = (VehicleDrawing.GROUND * scale).dp)
                .wrapContentSize(Alignment.BottomCenter, unbounded = true)
                .size((VehicleDrawing.WIDTH * scale).dp, (VehicleDrawing.HEIGHT * scale).dp)
        )
    }
}

/** Le même véhicule de profil, sans ombre : il vient à un arrêt ([ApproachTrack]), l'avant et les roues dans le coin en bas à droite. */
@Composable
fun VehicleProfile(model: VehicleModel, modifier: Modifier = Modifier) {
    Image(
        bitmap = ImageBitmap.imageResource(model.drawings.profile),
        contentDescription = null,
        alignment = Alignment.BottomEnd,
        contentScale = ContentScale.Fit,
        filterQuality = FilterQuality.High,
        modifier = modifier.size(ApproachTrack.VEHICLE_WIDTH.dp, ApproachTrack.VEHICLE_HEIGHT.dp)
    )
}

/**
 * Carte qui laisse dépasser ce qu'on y pose : les perches d'un trolleybus sortent par le haut, là où une
 * `Surface` les couperait net.
 */
fun Modifier.openCard(shape: Shape, color: Color, elevation: Dp = 0.dp, border: BorderStroke? = null): Modifier =
    fillMaxWidth()
        .shadow(elevation, shape, clip = false)
        .background(color, shape)
        .then(if (border != null) Modifier.border(border, shape) else Modifier)

/** Le grand dessin d'un modèle, sans ligne sur sa girouette. */
@get:DrawableRes
internal val VehicleModel.largeDrawing: Int get() = drawings.large

/** Les images d'un modèle : petite, grande, embêtée et de profil, chacune avec sa version sombre (drawable-night). */
private class Drawings(
    @param:DrawableRes val small: Int, @param:DrawableRes val large: Int, @param:DrawableRes val worried: Int, @param:DrawableRes val profile: Int
)

private val VehicleModel.drawings: Drawings
    get() = when (this) {
        VehicleModel.METRO -> Drawings(R.drawable.vehicule_metro, R.drawable.vehicule_metro_grand, R.drawable.vehicule_metro_embete, R.drawable.vehicule_metro_profil)
        VehicleModel.FUNICULAR -> Drawings(R.drawable.vehicule_funicular, R.drawable.vehicule_funicular_grand, R.drawable.vehicule_funicular_embete, R.drawable.vehicule_funicular_profil)
        VehicleModel.TRAM -> Drawings(R.drawable.vehicule_tram, R.drawable.vehicule_tram_grand, R.drawable.vehicule_tram_embete, R.drawable.vehicule_tram_profil)
        VehicleModel.TRAMBUS -> Drawings(R.drawable.vehicule_trambus, R.drawable.vehicule_trambus_grand, R.drawable.vehicule_trambus_embete, R.drawable.vehicule_trambus_profil)
        VehicleModel.TROLLEYBUS -> Drawings(R.drawable.vehicule_trolley, R.drawable.vehicule_trolley_grand, R.drawable.vehicule_trolley_embete, R.drawable.vehicule_trolley_profil)
        VehicleModel.BUS -> Drawings(R.drawable.vehicule_bus, R.drawable.vehicule_bus_grand, R.drawable.vehicule_bus_embete, R.drawable.vehicule_bus_profil)
        VehicleModel.ARTICULATED_BUS -> Drawings(R.drawable.vehicule_articule, R.drawable.vehicule_articule_grand, R.drawable.vehicule_articule_embete, R.drawable.vehicule_articule_profil)
        VehicleModel.NAVIGONE -> Drawings(R.drawable.vehicule_navigone, R.drawable.vehicule_navigone_grand, R.drawable.vehicule_navigone_embete, R.drawable.vehicule_navigone_profil)
    }
