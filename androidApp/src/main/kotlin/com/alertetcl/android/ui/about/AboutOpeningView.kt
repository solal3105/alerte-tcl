package com.alertetcl.android.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.alertetcl.android.ui.film.FilmView
import com.alertetcl.android.ui.theme.compose
import com.alertetcl.shared.design.AboutOpening
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.Film
import com.alertetcl.shared.models.About

/**
 * Le haut de la page « À propos », large de [width] et jusque sous la barre d'état : le tram de l'icône de l'application, en
 * grand, sur le vert et le bleu de l'icône, puis le nom de l'application et sa promesse (parité iOS AboutOpeningView).
 *
 * @param isVisible faux quand la page a défilé plus bas.
 */
@Composable
internal fun AboutOpeningView(width: Dp, isVisible: Boolean, modifier: Modifier = Modifier) {
    val opening = remember(width) { AboutOpening(width.value.toDouble()) }
    val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val greens = AppColors.openingGreen.map { it.compose() }
    val blue = AppColors.openingBlue.compose()
    val textColor = AppColors.onOpening.compose()
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp))
            .background(Brush.verticalGradient(greens))
            .drawBehind { translate(top = statusBar.toPx()) { drawPath(opening.sector.path(density), blue) } }
            .padding(top = statusBar, bottom = 30.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.fillMaxWidth().height(opening.height.dp)) {
            FilmView(
                Film.ABOUT,
                Modifier.offset(opening.filmLeft.dp, opening.filmTop.dp).wrapContentSize(Alignment.TopStart, unbounded = true).width(opening.filmWidth.dp),
                isPlaying = isVisible
            )
        }
        Column(Modifier.fadingAbove(statusBar).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                About.NAME, Modifier.semantics { heading() }, textColor, letterSpacing = (-0.022).em,
                style = if (width.isNarrow) balanced(41, 47, FontWeight.Bold, TextAlign.Center) else balanced(46, 52, FontWeight.Bold, TextAlign.Center)
            )
            Text(
                About.PROMISE, Modifier.padding(top = 3.dp), textColor,
                style = if (width.isNarrow) balanced(17, 24, align = TextAlign.Center) else balanced(18, 25, align = TextAlign.Center)
            )
        }
    }
}

/** Efface ce qui passe au-dessus de [bottom], le bas de la barre d'état, quand la page défile : l'heure reste lisible. */
@Composable
private fun Modifier.fadingAbove(bottom: Dp): Modifier {
    var top by remember { mutableFloatStateOf(Float.POSITIVE_INFINITY) }
    return onGloballyPositioned { top = it.positionInRoot().y }
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val edge = bottom.toPx() - top
            if (edge > 0f) {
                drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), edge - bottom.toPx() / 3, edge), blendMode = BlendMode.DstIn)
            }
        }
}
