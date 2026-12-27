package com.alertetcl.android.ui.about

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.alertetcl.shared.design.AboutImage
import com.alertetcl.shared.design.DrawnPoint

/**
 * Une image de la page « À propos », rangée avec l'application (dossier `apropos/`) et lue hors du fil de l'interface.
 *
 * @param tint colore un signe, qui n'est qu'une forme.
 */
@Composable
internal fun AboutPicture(
    image: AboutImage,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
    contentScale: ContentScale = ContentScale.FillBounds,
    alignment: Alignment = Alignment.Center,
    tint: Color? = null
) {
    AsyncImage(
        "file:///android_asset/${image.file}", contentDescription, modifier,
        alignment = alignment, contentScale = contentScale, colorFilter = tint?.let(ColorFilter::tint), filterQuality = FilterQuality.High
    )
}

/** Le tracé qui relie ces points, dont l'unité vaut [unit] pixels. */
internal fun List<DrawnPoint>.path(unit: Float): Path = Path().also { path ->
    forEachIndexed { rank, point ->
        val x = point.x.toFloat() * unit
        val y = point.y.toFloat() * unit
        if (rank == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
}

/** Un trait qui se dessine peu à peu. */
internal class GrowingLine(points: List<DrawnPoint>, unit: Float) {
    private val whole = points.path(unit)
    private val measure = PathMeasure().apply { setPath(whole, forceClosed = false) }
    private val begun = Path()

    /** Son début, jusqu'à [share] de sa longueur ; nul tant que rien n'est dessiné. */
    fun upTo(share: Double): Path? = when {
        share <= 0 -> null
        share >= 1 -> whole
        else -> begun.apply {
            rewind()
            measure.getSegment(0f, measure.length * share.toFloat(), this)
        }
    }
}
