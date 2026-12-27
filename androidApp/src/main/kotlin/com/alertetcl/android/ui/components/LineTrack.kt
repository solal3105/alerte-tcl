package com.alertetcl.android.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.alertetcl.shared.design.TrackStop

// Une ligne et ses arrêts, dessinés partout de la même façon : sous le véhicule d'une fiche, devant celui qui vient à un arrêt, dans les
// listes d'arrêts. Mesures : module partagé (VehicleTracks.kt). Parité iOS : LineTrack.swift.

/** Un arrêt : un anneau de [size] points qui cache la ligne sous lui, son trait de [border] ; [inside] est la couleur du fond. */
fun DrawScope.drawTrackStop(center: Offset, size: Double, border: Double, color: Color, inside: Color, opacity: Float = 1f) {
    val radius = size.dp.toPx() / 2
    val stroke = border.dp.toPx()
    drawCircle(inside, radius, center)
    drawCircle(color, radius - stroke / 2, center, opacity, Stroke(stroke))
}

/** Une rangée d'une liste d'arrêts : la ligne ([ListedStop]) y prend toute la hauteur, celle du texte s'il est très grand. */
fun Modifier.listedStop(): Modifier = fillMaxWidth().heightIn(min = TrackStop.LIST_ROW.dp).height(IntrinsicSize.Min)

/**
 * La ligne dans une rangée d'une liste d'arrêts : elle vient de la rangée d'avant ([comesFrom]) et va vers la suivante ([goesOn]). Sans
 * [stop], elle est en pointillés : des arrêts y sont repliés.
 */
@Composable
fun ListedStop(stop: TrackStop?, color: Color, inside: Color, comesFrom: Boolean, goesOn: Boolean) {
    Canvas(Modifier.width(TrackStop.LIST_WIDTH.dp).fillMaxHeight()) {
        val dashes = if (stop == null) 4.dp.toPx().let { PathEffect.dashPathEffect(floatArrayOf(it, it)) } else null
        drawLine(
            color, Offset(center.x, if (comesFrom) 0f else center.y), Offset(center.x, if (goesOn) size.height else center.y),
            TrackStop.LIST_RAIL.dp.toPx(), pathEffect = dashes
        )
        if (stop != null) drawTrackStop(center, stop.size, stop.border, color, inside)
    }
}
