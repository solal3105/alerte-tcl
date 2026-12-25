package com.alertetcl.android.ui.about

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.colorFromHex
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.android.ui.openUrl
import com.alertetcl.android.ui.theme.compose
import com.alertetcl.shared.design.AboutImage
import com.alertetcl.shared.design.CityPoster
import com.alertetcl.shared.design.NetworkPoster
import com.alertetcl.shared.design.NightPoster
import com.alertetcl.shared.design.PosterFrame
import com.alertetcl.shared.models.About
import com.alertetcl.shared.models.OtherProject
import com.alertetcl.shared.models.Phone

/**
 * Les autres projets de Solal, chacun sur une grande affiche à ses propres couleurs, qui l'ouvre (parité iOS ProjectPosters).
 * Leurs dessins et leurs mouvements viennent du module partagé.
 *
 * @param tabBar la hauteur que la barre d'onglets couvre, en bas de la page.
 */
@Composable
internal fun ProjectPosters(tabBar: Dp) {
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        NextLinePoster(tabBar)
        BuildingSitesPoster(tabBar)
        OpenWindowsPoster(tabBar)
    }
}

// ── Prochaine ligne ─────────────────────────────────────────────────

@Composable
private fun NextLinePoster(tabBar: Dp) {
    val project = OtherProject.PROCHAINE_LIGNE
    val red = colorFromHex(NetworkPoster.RED)
    val font = rememberPosterFont("Figtree-Black.ttf")
    Poster(project, red, NetworkPoster.DURATION, tabBar) { time ->
        AboutPicture(AboutImage.NETWORK_MAP, Modifier.fillMaxSize())
        Network(red, time)
        PosterBottom(
            font, button = Color.White, onButton = red,
            title = {
                val letters = Lettering(font, 41, lineHeight = 0.97, tracking = -0.03)
                Lines(NetworkPoster.TITLE.substringBeforeLast('\n'), letters, Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Lines(NetworkPoster.TITLE.substringAfterLast('\n'), letters, Color.White)
                    Year(letters, red, time)
                }
            },
            logo = {
                AboutPicture(AboutImage.PROCHAINE_LIGNE, Modifier.size(44.dp))
                Lines(project.title.replace(' ', '\n'), Lettering(font, 19, lineHeight = 0.95, tracking = -0.02), Color.White)
            }
        )
    }
}

/** Le réseau, une ligne après l'autre, chacune par-dessus les précédentes. */
@Composable
private fun Network(red: Color, time: () -> Double) {
    val lines = remember { NetworkPoster.lines.map { it to GrowingLine(it.points, unit = 1f) } }
    Canvas(Modifier.fillMaxSize()) {
        val t = time()
        fun stroke(width: Double) = Stroke(width.toFloat(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(size.width / NetworkPoster.WIDTH.toFloat(), pivot = Offset.Zero) {
            lines.forEach { (line, drawing) ->
                val path = drawing.upTo(line.drawn(t)) ?: return@forEach
                drawPath(path, red, style = stroke(NetworkPoster.CASING))
                drawPath(path, Color.White, style = stroke(NetworkPoster.STROKE))
            }
            NetworkPoster.stops.forEach { stop ->
                val scale = stop.scale(t)
                val center = Offset(stop.at.x.toFloat(), stop.at.y.toFloat())
                val radius = (NetworkPoster.STOP_RADIUS * scale).toFloat()
                drawCircle(red, radius, center)
                drawCircle(Color.White, radius, center, style = stroke(NetworkPoster.STOP_STROKE * scale))
            }
        }
    }
}

/** L'année qui défile, sur une étiquette un peu penchée. */
@Composable
private fun Year(letters: Lettering, color: Color, time: () -> Double) {
    val year by remember { derivedStateOf { NetworkPoster.year(time()) } }
    Box(
        Modifier
            .rotate(-2.5f)
            .drawBehind {
                val margin = 1.5.dp.toPx()
                val label = size.copy(height = size.height + 2 * margin)
                val corner = CornerRadius(8.dp.toPx())
                drawRoundRect(Color.Black.copy(alpha = 0.3f), Offset(0f, margin), label, corner)
                drawRoundRect(Color.White, Offset(0f, -margin), label, corner)
            }
            .padding(horizontal = 6.5.dp)
    ) { Lines("$year", letters, color) }
}

// ── Open Projets ────────────────────────────────────────────────────

@Composable
private fun BuildingSitesPoster(tabBar: Dp) {
    val project = OtherProject.OPEN_PROJETS
    val background = colorFromHex(CityPoster.BACKGROUND)
    val color = colorFromHex(CityPoster.TEXT)
    val font = rememberPosterFont("Geist-SemiBold.ttf")
    Poster(project, background, CityPoster.DURATION, tabBar) { time ->
        AboutPicture(
            AboutImage.PART_DIEU,
            Modifier.fillMaxWidth().aspectRatio(1120f / 1010f).graphicsLayer {
                val zoom = CityPoster.zoom(time()).toFloat()
                scaleX = zoom
                scaleY = zoom
                transformOrigin = TransformOrigin(0.5f, 0.4f)
            }
        )
        PosterBottom(
            font, button = color, onButton = background, Modifier.background(background),
            title = { Lines(project.pitch, Lettering(font, 29, lineHeight = 1.08, tracking = -0.035), color) },
            logo = { AboutPicture(AboutImage.OPEN_PROJETS, Modifier.height(42.dp).aspectRatio(443f / 168f)) }
        )
    }
}

// ── Nadir ───────────────────────────────────────────────────────────

@Composable
private fun OpenWindowsPoster(tabBar: Dp) {
    val project = OtherProject.NADIR
    val font = FontFamily.Default
    Poster(project, NightPoster.background.compose(), NightPoster.DURATION, tabBar) { time ->
        Night(time)
        PosterBottom(
            font, button = Color.White, onButton = Color.Black,
            title = { Lines(project.pitch.uppercase(), Lettering(font, 30, lineHeight = 1.0, tracking = -0.045), Color.White) },
            logo = {
                val shape = RoundedCornerShape(11.dp)
                AboutPicture(AboutImage.NADIR, Modifier.size(44.dp).clip(shape).border(1.dp, Color.White.copy(alpha = 0.16f), shape))
                Lines(project.title.uppercase(), Lettering(font, 21, lineHeight = 1.0, tracking = -0.01), Color.White)
            }
        )
    }
}

/** Les deux températures de la nuit, et les heures où ouvrir. */
@Composable
private fun Night(time: () -> Double) {
    val unit = LocalDensity.current.density
    val outside = remember(unit) { NightPoster.outside.path(unit) }
    val inside = remember(unit) { GrowingLine(NightPoster.inside, unit) }
    val underInside = remember(unit) {
        NightPoster.inside.path(unit).apply {
            lineTo(NightPoster.WIDTH.toFloat() * unit, NightPoster.FLOOR.toFloat() * unit)
            lineTo(0f, NightPoster.FLOOR.toFloat() * unit)
        }
    }
    val outsideColor = colorFromHex(NightPoster.OUTSIDE)
    val insideColor = colorFromHex(NightPoster.INSIDE)
    val openColor = colorFromHex(NightPoster.OPEN)
    val measurer = rememberTextMeasurer()
    val labels = remember(unit) {
        NightPoster.labels.map { label ->
            val weight = if (label.isHour) FontWeight.SemiBold else FontWeight.Normal
            val style = TextStyle(colorFromHex(label.color), 15.sp, weight, fontFamily = FontFamily.Monospace)
            val text = measurer.measure(label.text, style)
            val left = label.x.toFloat() * unit - text.size.width * if (label.isHour) 0.5f else 1f
            text to Offset(left, label.y.toFloat() * unit - text.firstBaseline)
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val t = time()
        val captions = NightPoster.captions(t).toFloat()
        fun stroke(width: Double) = Stroke(width.toFloat() * unit, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val floor = NightPoster.FLOOR.toFloat() * unit
        val open = floor * NightPoster.openHours(t).toFloat()
        drawRect(
            openColor, Offset(NightPoster.OPENS.toFloat() * unit, floor - open),
            Size((NightPoster.CLOSES - NightPoster.OPENS).toFloat() * unit, open), NightPoster.OPEN_OPACITY.toFloat()
        )
        drawPath(underInside, insideColor, NightPoster.INSIDE_OPACITY.toFloat() * captions)
        drawPath(outside, outsideColor, style = stroke(NightPoster.OUTSIDE_STROKE))
        inside.upTo(NightPoster.insideDrawn(t))?.let { drawPath(it, insideColor, style = stroke(NightPoster.INSIDE_STROKE)) }
        labels.forEach { (text, place) -> drawText(text, topLeft = place, alpha = captions) }
    }
}

// ── Le cadre et les textes des affiches ─────────────────────────────

/**
 * Une affiche. Elle est dessinée à la taille de [PosterFrame], puis tout ce qu'elle porte, textes compris, est mis à l'échelle
 * de la page. [content] reçoit le temps écoulé depuis qu'on lit son titre, au-dessus de la barre d'onglets : elle s'anime une
 * seule fois, pendant [duration] secondes, et se montre finie si les animations sont réduites.
 */
@Composable
private fun Poster(
    project: OtherProject, background: Color, duration: Double, tabBar: Dp, content: @Composable BoxScope.(time: () -> Double) -> Unit
) {
    val context = LocalContext.current
    val isStill = rememberReducedMotion()
    var time by remember { mutableDoubleStateOf(if (isStill) duration else 0.0) }
    var isSeen by remember { mutableStateOf(false) }
    LaunchedEffect(isSeen) {
        if (!isSeen) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (time < duration) withFrameNanos { time = (it - start) / 1e9 }
    }
    val touches = remember { MutableInteractionSource() }
    val isPressed by touches.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.975f else 1f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMediumLow))
    BoxWithConstraints(Modifier.fillMaxWidth().aspectRatio((PosterFrame.WIDTH / PosterFrame.HEIGHT).toFloat())) {
        val density = LocalDensity.current.density * maxWidth.value / PosterFrame.WIDTH.toFloat()
        val covered = with(LocalDensity.current) { tabBar.toPx() }
        CompositionLocalProvider(LocalDensity provides Density(density, fontScale = 1f)) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onGloballyPositioned {
                        val titleBottom = it.positionInRoot().y + it.size.height * PosterFrame.TITLE_BOTTOM
                        if (titleBottom <= it.findRootCoordinates().size.height - covered) isSeen = true
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(RoundedCornerShape(36.dp))
                    .background(background)
                    .clickable(touches, indication = null, onClickLabel = About.OPEN_PROJECT, role = Role.Button) {
                        openUrl(context, project.address(Phone.ANDROID))
                    }
                    .clearAndSetSemantics { contentDescription = project.spoken }
            ) { content { time } }
        }
    }
}

/** Le bas d'une affiche : son titre, puis le logo du projet et le bouton qui l'ouvre. */
@Composable
private fun BoxScope.PosterBottom(
    font: FontFamily, button: Color, onButton: Color, modifier: Modifier = Modifier,
    title: @Composable () -> Unit, logo: @Composable () -> Unit
) {
    Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().then(modifier).padding(horizontal = 22.dp, vertical = 20.dp)) {
        title()
        Row(Modifier.padding(top = 20.dp), Arrangement.spacedBy(11.dp), Alignment.CenterVertically) {
            logo()
            Spacer(Modifier.weight(1f))
            Text(
                About.OPEN_PROJECT, Modifier.background(button, CircleShape).padding(horizontal = 20.dp).height(38.dp).wrapContentHeight(),
                style = TextStyle(onButton, 17.sp, FontWeight.SemiBold, fontFamily = font)
            )
        }
    }
}

/** Les lettres d'une affiche ; leur interligne et leur écart, plus serrés que la police ne les veut, sont en parts de leur [size]. */
private class Lettering(val font: FontFamily, val size: Int, val lineHeight: Double, val tracking: Double)

/** Des lignes d'affiche. Un texte garde toute la hauteur de sa police : c'est la place donnée à chaque ligne qui les resserre. */
@Composable
private fun Lines(text: String, letters: Lettering, color: Color) {
    val style = TextStyle(color, letters.size.sp, FontWeight.ExtraBold, fontFamily = letters.font, letterSpacing = letters.tracking.em)
    Column {
        text.lines().forEach {
            Text(it, Modifier.height((letters.size * letters.lineHeight).dp).wrapContentHeight(unbounded = true), softWrap = false, style = style)
        }
    }
}

/** La police d'un projet, rangée avec ses images ; elle n'a qu'une graisse, déjà grasse. */
@Composable
private fun rememberPosterFont(file: String): FontFamily {
    val assets = LocalContext.current.assets
    return remember(assets) { FontFamily(Font(file, assets, FontWeight.Bold)) }
}
