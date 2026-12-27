package com.alertetcl.android.ui.velov

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.components.LineNumberText
import com.alertetcl.android.ui.components.Rolling
import com.alertetcl.android.ui.components.glass
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.models.VelovChanceLevel
import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovForecast
import com.alertetcl.shared.models.VelovForecastChartPoint
import com.alertetcl.shared.models.VelovForecastMapPanel
import com.alertetcl.shared.models.VelovForecastPanel
import com.alertetcl.shared.models.VelovForecastReadout
import com.alertetcl.shared.models.VelovForecastSheet
import com.alertetcl.shared.models.VelovForecastTick
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovTexts
import kotlin.math.roundToInt

// Prévision Vélo'v à l'écran : le bloc de la fiche d'une station (graphique des 24 heures, bande des
// chances et repère qui suit le doigt), la bande de la fiche compacte et la barre d'heure de la carte.
// Textes, nombres et paliers viennent du module partagé (`VelovForecastSheet`, `VelovForecastMapPanel`) ;
// ce fichier ne calcule que de la géométrie.
//
// Pour que le repère suive le doigt, l'échéance n'est lue que par ce qui en dépend : le chiffre et « Plus
// sûr à côté » se recomposent à chaque cran, le repère du graphique se redessine seul sur sa propre
// couche, et les courbes ne sont tracées qu'une fois par filtre et par taille.

/**
 * Marge de chaque côté de l'axe des heures, commune au graphique, à la bande des chances et aux heures :
 * une échéance tombe à la même abscisse sur les trois, et le pouce de l'intro, plus étroit que la marge,
 * ne dépasse pas de la bande à la première ni à la dernière échéance. C'est aussi la marge du texte de la
 * fiche.
 */
internal val AxisInset = 16.dp
private val ChartHeight = 190.dp
private val ThumbRadius = 13.dp
private val TrackThickness = 8.dp

/** Hauteur de la barre d'heure de la carte, et place que la carte garde sous ses mentions quand elle est là. */
val VelovTimeBarHeight = 50.dp
private val TimeBarThumbRadius = 12.dp
private val TimeBarLine = 4.dp

/** Largeur utile de l'axe des heures dans une largeur de [width] pixels. */
private fun Density.axisSpan(width: Float): Float = (width - 2 * AxisInset.toPx()).coerceAtLeast(1f)

/** Abscisse d'une place sur l'axe des heures, de 0 (maintenant) à 1 (dernière échéance). */
private fun Density.axisX(position: Float, width: Float): Float = AxisInset.toPx() + position * axisSpan(width)

/** L'échéance la plus proche de l'abscisse [x] : l'inverse de [axisX]. */
private fun Density.stepAt(x: Float, width: Float): Int {
    val position = ((x - AxisInset.toPx()) / axisSpan(width)).coerceIn(0f, 1f)
    return (position * VelovForecast.STEP_COUNT).roundToInt()
}

/**
 * Ce que la fiche d'une station montre de sa prévision : la carte du graphique, puis « Plus sûr à côté »
 * quand il y a lieu. [forecast] est null le temps du calcul : la place du graphique est alors gardée.
 * Le curseur part de [initialStep], l'échéance de la carte à l'ouverture, et reste où il est quand la
 * fiche passe à une station voisine.
 */
@Composable
fun VelovForecastSection(
    forecast: VelovForecastSheet?,
    filter: VelovFilter,
    onFilter: (VelovFilter) -> Unit,
    initialStep: Int,
    onOpenStation: (VelovStation) -> Unit
) {
    val step = rememberSaveable { mutableIntStateOf(initialStep) }
    // Ce qui est prévu à l'échéance du curseur, calculé une fois par cran et lu seulement par ce qui l'affiche.
    val readout = forecast?.let { sheet -> remember(sheet, filter) { derivedStateOf { sheet.readout(filter, step.intValue) } } }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        VelovCard {
            VelovFilterBar(filter, onFilter, Modifier.padding(horizontal = AxisInset).fillMaxWidth())
            if (forecast == null || readout == null) {
                Spacer(Modifier.height(ChartHeight))
            } else {
                VelovForecastReadings(remember(forecast, filter) { forecast.panel(filter) }, readout, step)
            }
        }
        if (readout != null) VelovSaferNearby(readout, onOpenStation)
    }
}

/** Carte de la fiche : une surface discrète, sans marge horizontale pour que le graphique aille d'un bord à l'autre. */
@Composable
internal fun VelovCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

/**
 * Ce qui est prévu à l'échéance choisie, le graphique des 24 heures, la bande des chances et les heures,
 * sur lesquels le doigt glisse, puis la période à risque. Ne lit pas l'échéance elle-même : il ne se
 * recompose pas quand le repère glisse.
 */
@Composable
private fun VelovForecastReadings(panel: VelovForecastPanel, readout: State<VelovForecastReadout>, step: MutableIntState) {
    VelovReadout(readout)
    VelovScrubColumn(step, description = { readout.value.let { "${it.time}, ${it.count}" } }) {
        VelovForecastChart(panel, step = { step.intValue.toFloat() })
        VelovChanceBand(panel.trackLevels)
        VelovTickRow(panel.ticks)
    }
    panel.risk?.let { risk ->
        HorizontalDivider(modifier = Modifier.padding(horizontal = AxisInset))
        VelovRiskRow(risk, Modifier.padding(horizontal = AxisInset))
    }
}

/**
 * Ce qui est posé sur l'axe des heures de la fiche (graphique, bande, heures), sous le doigt : un toucher
 * ou un glissement horizontal choisit l'échéance, et les lecteurs d'écran le règlent comme un curseur.
 * L'échéance est lue ici : à chaque cran, seul ce cadre se recompose, pas ce qu'il porte.
 */
@Composable
private fun VelovScrubColumn(step: MutableIntState, description: () -> String, content: @Composable ColumnScope.() -> Unit) {
    val current = step.intValue
    val move = { target: Int -> step.intValue = target }
    Column(
        modifier = Modifier
            .timeScrub({ step.intValue }, move)
            .semantics {
                contentDescription = VelovTexts.SLIDER_LABEL
                stateDescription = description()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = current.toFloat(),
                    range = 0f..VelovForecast.STEP_COUNT.toFloat(),
                    steps = VelovForecast.STEP_COUNT - 1
                )
                setProgress { target ->
                    move(target.roundToInt().coerceIn(0, VelovForecast.STEP_COUNT))
                    true
                }
            },
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

/**
 * La période à risque (« Souvent vide de 9 h à 10 h 15 ») : un triangle et sa phrase, à la couleur de
 * l'avertissement, sur la fiche comme sur la fiche compacte.
 */
@Composable
internal fun VelovRiskRow(risk: String, modifier: Modifier = Modifier) {
    val color = Tokens.warning
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Filled.Warning, null, tint = color, modifier = Modifier.size(18.dp))
        Text(risk, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/**
 * L'heure de l'échéance, le chiffre principal et sa fiabilité ; en face, la chance et son palier dans la
 * couleur du palier. Les lignes gardent leur place même vides (échéance « maintenant ») : le graphique
 * ne bouge pas sous le doigt quand le curseur quitte la première échéance. Avec [rolls] (intro), chaque
 * texte qui change défile ; sous le doigt, dans la fiche, il change sur place.
 */
@Composable
internal fun VelovReadout(readout: State<VelovForecastReadout>, rolls: Boolean = false) {
    val shown = readout.value
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.padding(horizontal = AxisInset).fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Rolling(shown.time, rolls) { Text(it, style = MaterialTheme.typography.labelLarge, color = secondary, maxLines = 1) }
            // Même règle que les numéros de ligne : une seule ligne, qui rapetisse plutôt que d'être coupée.
            Rolling(shown.count, rolls) { LineNumberText(it, color = MaterialTheme.colorScheme.onSurface, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
            Rolling(shown.reliability.orEmpty(), rolls) { Text(it, style = MaterialTheme.typography.bodySmall, color = secondary, maxLines = 1) }
        }
        Rolling(shown.chance, rolls, alignment = Alignment.BottomEnd) { chance ->
            if (chance != null) {
                val color = Tokens.velovChance(chance.level)
                Column(horizontalAlignment = Alignment.End) {
                    Text(chance.text, fontSize = 30.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
                    Text(chance.level.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1)
                }
            }
        }
    }
}

/** Le cadre du graphique dans une surface de [size] : bords de l'échelle et place de chaque point sur les deux axes. */
internal class ChartFrame(private val density: Density, private val size: Size, private val scaleMax: Int) {
    val top = with(density) { 10.dp.toPx() }
    val bottom = size.height - with(density) { 6.dp.toPx() }
    val left = density.axisX(0f, size.width)
    val right = density.axisX(1f, size.width)

    fun x(position: Double): Float = density.axisX(position.toFloat(), size.width)
    fun y(count: Double): Float = bottom - (count / scaleMax).toFloat() * (bottom - top)

    /** Tracé d'une courbe d'un bout à l'autre ; avec [back], la bande refermée entre les deux courbes. */
    fun outline(
        points: List<VelovForecastChartPoint>,
        forward: (VelovForecastChartPoint) -> Double,
        back: ((VelovForecastChartPoint) -> Double)? = null
    ): Path = Path().apply {
        points.forEachIndexed { rank, point ->
            if (rank == 0) moveTo(x(point.position), y(forward(point))) else lineTo(x(point.position), y(forward(point)))
        }
        if (back != null) {
            points.asReversed().forEach { point -> lineTo(x(point.position), y(back(point))) }
            close()
        }
    }
}

/**
 * Le point du graphique à l'échéance [step] ; entre deux échéances, quand le curseur de l'intro glisse,
 * le point qui les sépare dans la même proportion.
 */
internal fun VelovForecastPanel.pointAt(step: Float): VelovForecastChartPoint {
    val at = step.coerceIn(0f, points.lastIndex.toFloat())
    val below = at.toInt()
    val fraction = at - below
    return if (fraction == 0f) points[below] else points[below].towards(points[below + 1], fraction)
}

/** Le point situé à [fraction] du chemin de celui-ci à [other], sur chaque courbe. */
private fun VelovForecastChartPoint.towards(other: VelovForecastChartPoint, fraction: Float): VelovForecastChartPoint {
    fun mix(from: Double, to: Double) = from + (to - from) * fraction
    return VelovForecastChartPoint(
        position = mix(position, other.position),
        median = mix(median, other.median),
        low = mix(low, other.low),
        high = mix(high, other.high),
        midLow = mix(midLow, other.midLow),
        midHigh = mix(midHigh, other.midHigh)
    )
}

/**
 * Graphique des 24 heures : la valeur la plus probable (trait), la fourchette 10-90 (bande claire) et la
 * fourchette 30-70 (bande soutenue), à l'accent, sur une échelle de 0 à [VelovForecastPanel.scaleMax],
 * seul nombre écrit. Un trait pointillé marque minuit ; le repère montre l'échéance [step] (aucun
 * repère sans [step]).
 *
 * Deux couches : le fond (échelle, minuit, bandes et trait), tracé une fois par panneau et par taille, et
 * le repère, sur sa propre couche, qui lit l'échéance au moment de dessiner : seul lui se redessine
 * quand le doigt glisse. [reveal] (intro) ne laisse voir les courbes que jusqu'à cette part de l'axe,
 * de 0 à 1, une pointe sur le bout du trait ; le repère n'apparaît qu'une fois les courbes entières.
 */
@Composable
internal fun VelovForecastChart(panel: VelovForecastPanel, step: (() -> Float)?, reveal: () -> Float = { 1f }) {
    val accent = Tokens.accent
    val rule = MaterialTheme.colorScheme.outlineVariant
    val cursor = MaterialTheme.colorScheme.onSurface
    val dot = MaterialTheme.colorScheme.surface
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(ChartHeight)
            .semantics { contentDescription = VelovTexts.CHART_LABEL }
    ) {
        Spacer(
            modifier = Modifier.matchParentSize().drawWithCache {
                val frame = ChartFrame(this, size, panel.scaleMax)
                val wide = frame.outline(panel.points, VelovForecastChartPoint::high, VelovForecastChartPoint::low)
                val core = frame.outline(panel.points, VelovForecastChartPoint::midHigh, VelovForecastChartPoint::midLow)
                val median = frame.outline(panel.points, VelovForecastChartPoint::median)
                val medianStroke = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                val hairline = 1.dp.toPx()
                val labelTop = frame.top + 2.dp.toPx()
                val scale = measurer.measure(panel.scaleMax.toString(), labelStyle)
                // Minuit et le jour qui commence, écrit à droite du trait, ou à gauche s'il buterait sur le nombre de l'échelle.
                val midnight = panel.midnight?.let { tick ->
                    val at = frame.x(tick.position)
                    val day = measurer.measure(tick.label, labelStyle)
                    val gap = 5.dp.toPx()
                    val fits = at + gap + day.size.width <= frame.right - scale.size.width - gap
                    Triple(at, day, if (fits) at + gap else at - gap - day.size.width)
                }
                val dash = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx()))
                val tipRadius = 4.dp.toPx()
                onDrawBehind {
                    // Échelle : le zéro, le haut de l'axe et son nombre.
                    drawLine(rule, Offset(frame.left, frame.bottom), Offset(frame.right, frame.bottom), strokeWidth = hairline)
                    drawLine(rule, Offset(frame.left, frame.top), Offset(frame.right, frame.top), strokeWidth = hairline)
                    drawText(scale, topLeft = Offset(frame.right - scale.size.width, labelTop))
                    midnight?.let { (at, day, dayX) ->
                        drawLine(rule, Offset(at, frame.top), Offset(at, frame.bottom), strokeWidth = hairline, pathEffect = dash)
                        drawText(day, topLeft = Offset(dayX, labelTop))
                    }
                    fun DrawScope.curves() {
                        drawPath(wide, accent, alpha = 0.16f)
                        drawPath(core, accent, alpha = 0.30f)
                        drawPath(median, accent, style = medianStroke)
                    }
                    val shown = reveal()
                    if (shown >= 1f) {
                        curves()
                    } else if (shown > 0f) {
                        val tip = panel.pointAt(shown * VelovForecast.STEP_COUNT)
                        val tipX = frame.x(tip.position)
                        clipRect(right = tipX) { curves() }
                        drawCircle(accent, radius = tipRadius, center = Offset(tipX, frame.y(tip.median)))
                    }
                }
            }
        )
        // Repère : un trait qui descend jusqu'à la bande des chances, la fourchette de l'échéance en gras
        // (réduite à un point à la première, qui est l'état réel) et la valeur la plus probable.
        if (step != null) Spacer(
            modifier = Modifier.matchParentSize().graphicsLayer { }.drawBehind {
                if (reveal() < 1f) return@drawBehind
                val point = panel.pointAt(step())
                val frame = ChartFrame(this, size, panel.scaleMax)
                val at = frame.x(point.position)
                val center = Offset(at, frame.y(point.median))
                drawLine(cursor, Offset(at, frame.top), Offset(at, size.height), strokeWidth = 1.5.dp.toPx())
                drawLine(accent, Offset(at, frame.y(point.high)), Offset(at, frame.y(point.low)), strokeWidth = 7.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(dot, radius = 5.5.dp.toPx(), center = center)
                drawCircle(accent, radius = 5.5.dp.toPx(), center = center, style = Stroke(width = 3.dp.toPx()))
            }
        )
    }
}

/**
 * Fait suivre le doigt au repère sur tout ce qui est posé sur l'axe (graphique, bande, heures) : un
 * toucher ou un glissement horizontal choisit l'échéance sous le doigt. Un glissement vertical reste à
 * la feuille, qui défile ou se referme.
 */
@Composable
private fun Modifier.timeScrub(step: () -> Int, onStepChange: (Int) -> Unit): Modifier {
    val shown by rememberUpdatedState(step)
    val onStep by rememberUpdatedState(onStepChange)
    fun PointerInputScope.moveTo(x: Float) {
        val target = stepAt(x, size.width.toFloat())
        if (target != shown()) onStep(target)
    }
    return this
        .pointerInput(Unit) { detectTapGestures(onTap = { moveTo(it.x) }) }
        .pointerInput(Unit) {
            detectHorizontalDragGestures { change, _ ->
                change.consume()
                moveTo(change.position.x)
            }
        }
}

/**
 * La bande des 24 heures, colorée par palier de chance ([levels], un par échéance) : l'axe des heures de
 * la fiche et de la fiche compacte, sans pouce, puisque c'est le repère du graphique qui suit le doigt.
 * L'intro y pose un pouce à [thumb] (une échéance, entière ou non, quand il glisse de l'une à l'autre).
 * Les gestes et ce qu'entendent les lecteurs d'écran sont à l'appelant.
 */
@Composable
internal fun VelovChanceBand(levels: List<VelovChanceLevel>, thumb: (() -> Float)? = null) {
    val byLevel = VelovChanceLevel.entries.associateWith { Tokens.velovChanceTrack(it) }
    val colors = levels.map { byLevel.getValue(it) }
    // Les voisins de même palier sont peints d'un seul tenant, sans liseré entre eux.
    val runs = remember(levels) { levels.runs() }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (thumb == null) TrackThickness else ThumbRadius * 2 + 6.dp)
            .clearAndSetSemantics { }
    ) {
        val centerY = size.height / 2
        val thickness = TrackThickness.toPx()
        val bar = Rect(axisX(0f, size.width), centerY - thickness / 2, axisX(1f, size.width), centerY + thickness / 2)
        clipPath(Path().apply { addRoundRect(RoundRect(bar, CornerRadius(thickness / 2))) }) {
            // Le segment de rang i va de l'échéance i à la suivante.
            runs.forEach { run ->
                val start = axisX(run.first.toFloat() / VelovForecast.STEP_COUNT, size.width)
                val end = axisX((run.last + 1).toFloat() / VelovForecast.STEP_COUNT, size.width)
                drawRect(colors[run.first], Offset(start, bar.top), Size(end - start, bar.height))
            }
        }
        if (thumb != null) drawTimeThumb(Offset(axisX(thumb() / VelovForecast.STEP_COUNT, size.width), centerY), ThumbRadius.toPx())
    }
}

/** Les suites de valeurs voisines égales, chacune du rang de sa première à celui de sa dernière. */
private fun <T> List<T>.runs(): List<IntRange> {
    val runs = mutableListOf<IntRange>()
    var from = 0
    while (from < size) {
        var to = from + 1
        while (to < size && this[to] == this[from]) to++
        runs += from until to
        from = to
    }
    return runs
}

/** Pouce d'un curseur d'heure : blanc sur les deux thèmes, détaché de ce qu'il couvre par une ombre portée. */
private fun DrawScope.drawTimeThumb(center: Offset, radius: Float) {
    drawCircle(Color.Black.copy(alpha = 0.2f), radius = radius + 1.dp.toPx(), center = center + Offset(0f, 1.dp.toPx()))
    drawCircle(Color.White, radius = radius, center = center)
}

/**
 * Heures écrites sous la bande, chacune centrée sur sa place de l'axe sans sortir de la largeur, sauf
 * « Maintenant », qui part du début de la bande.
 */
@Composable
internal fun VelovTickRow(ticks: List<VelovForecastTick>) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Layout(
        content = { ticks.forEach { Text(it.label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1) } },
        // Repères visuels seulement : l'heure choisie est dite par ce qui porte l'axe.
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { }
    ) { measurables, constraints ->
        val labels = measurables.map { it.measure(Constraints()) }
        val width = constraints.maxWidth
        layout(width, labels.maxOfOrNull { it.height } ?: 0) {
            labels.forEachIndexed { rank, label ->
                val at = axisX(ticks[rank].position.toFloat(), width.toFloat())
                val left = if (ticks[rank].position == 0.0) at else at - label.width / 2f
                label.place(left.roundToInt().coerceIn(0, (width - label.width).coerceAtLeast(0)), 0)
            }
        }
    }
}

/**
 * « Plus sûr à côté » : les stations voisines où la chance est bonne à la même échéance ; en toucher une
 * ouvre sa fiche. Ne se recompose que quand la liste change, pas à chaque cran du curseur.
 */
@Composable
private fun VelovSaferNearby(readout: State<VelovForecastReadout>, onOpenStation: (VelovStation) -> Unit) {
    val neighbours by remember(readout) { derivedStateOf(structuralEqualityPolicy()) { readout.value.saferNearby } }
    if (neighbours.isEmpty()) return
    VelovCard {
        Text(
            VelovForecastSheet.SAFER_NEARBY_TITLE,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = AxisInset)
        )
        Column {
            neighbours.forEachIndexed { rank, neighbour ->
                if (rank > 0) HorizontalDivider(modifier = Modifier.padding(horizontal = AxisInset))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenStation(neighbour.station) }
                        .padding(horizontal = AxisInset, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(neighbour.station.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        Text(neighbour.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        neighbour.chance.text,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Tokens.velovChance(neighbour.chance.level),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * La barre d'heure de la carte des Vélo'v (parité iOS `VelovTimeBarFace`) : une ligne de verre, l'heure
 * que montrent les marqueurs à gauche, la piste au milieu, une croix à droite qui ramène à « Maintenant »
 * quand on l'a quitté. [position] place le pouce, de 0 (« Maintenant ») à 1 (dans 24 h). Sur la carte,
 * [onPosition] suit le doigt et [onReset] répond à la croix ; dans l'intro, sans eux, la barre ne répond
 * pas au doigt, son pouce glisse seul et [finger] pose sur lui le rond d'un doigt qui appuie. Sans
 * [framed], dans une fiche déjà de verre, la barre est posée sur un fond plein (jamais de verre dans du verre).
 */
@Composable
fun VelovTimeBar(
    panel: VelovForecastMapPanel,
    position: () -> Float,
    onPosition: ((Float) -> Unit)?,
    onReset: (() -> Unit)?,
    modifier: Modifier = Modifier,
    framed: Boolean = true,
    finger: () -> Float = { 0f }
) {
    // Un geste commencé sur la barre ne déplace pas la carte qui est dessous.
    val holdsTouch = if (onPosition != null) Modifier.pointerInput(Unit) { detectTapGestures { } } else Modifier
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .height(VelovTimeBarHeight)
            .then(if (framed) Modifier.glass(CircleShape, alpha = 0.86f) else Modifier.clip(CircleShape).background(Tokens.neutralFill))
            .then(holdsTouch)
            .padding(start = 18.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Assez large pour « Maintenant » : la piste ne bouge pas quand l'heure change.
        Column(modifier = Modifier.width(92.dp).clearAndSetSemantics { }) {
            Text(panel.time, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
            panel.day?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = secondary, maxLines = 1) }
        }
        VelovTimeBarTrack(panel, position, onPosition, finger, Modifier.weight(1f))
        // La croix garde sa place quand elle s'efface : la piste ne change pas de longueur.
        VelovCloseButton(
            label = VelovTexts.BACK_TO_NOW,
            onClick = onReset?.takeIf { panel.canReset },
            modifier = Modifier.alpha(if (panel.canReset) 1f else 0f)
        )
    }
}

/**
 * La piste fine de la barre d'heure : remplie à l'accent jusqu'au pouce, marquée d'un trait toutes les
 * 6 h ([VelovForecastMapPanel.marks]), le pouce blanc par-dessus. Le doigt la parcourt ([onPosition]) et
 * les lecteurs d'écran la règlent comme un curseur, par quart d'heure.
 */
@Composable
private fun VelovTimeBarTrack(
    panel: VelovForecastMapPanel,
    position: () -> Float,
    onPosition: ((Float) -> Unit)?,
    finger: () -> Float,
    modifier: Modifier
) {
    val accent = Tokens.accent
    val idle = Tokens.neutralBorder
    val mark = MaterialTheme.colorScheme.onSurfaceVariant
    val fingertip = MaterialTheme.colorScheme.onSurface
    val move by rememberUpdatedState(onPosition)
    fun Density.place(x: Float, width: Float): Float {
        val inset = TimeBarThumbRadius.toPx()
        return ((x - inset) / (width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
    }
    val gestures = if (onPosition == null) Modifier else Modifier
        .pointerInput(Unit) { detectTapGestures(onTap = { move?.invoke(place(it.x, size.width.toFloat())) }) }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(onDragStart = { move?.invoke(place(it.x, size.width.toFloat())) }) { change, _ ->
                change.consume()
                move?.invoke(place(change.position.x, size.width.toFloat()))
            }
        }
    val steps = VelovForecast.STEP_COUNT
    // Lue ici : à chaque cran, seule la piste se recompose, et les lecteurs d'écran entendent la bonne heure.
    val current = position()
    Canvas(
        modifier = modifier
            .fillMaxHeight()
            .then(gestures)
            .semantics {
                contentDescription = VelovTexts.SLIDER_LABEL
                stateDescription = panel.spoken
                progressBarRangeInfo = ProgressBarRangeInfo(current = current * steps, range = 0f..steps.toFloat(), steps = steps - 1)
                if (onPosition != null) setProgress { target ->
                    onPosition(target.roundToInt().coerceIn(0, steps).toFloat() / steps)
                    true
                }
            }
    ) {
        val inset = TimeBarThumbRadius.toPx()
        fun x(place: Float) = inset + place * (size.width - 2 * inset).coerceAtLeast(1f)
        val midY = size.height / 2
        val line = TimeBarLine.toPx()
        val radius = CornerRadius(line / 2)
        val shown = current
        drawRoundRect(idle, Offset(x(0f), midY - line / 2), Size(x(1f) - x(0f), line), radius)
        drawRoundRect(accent, Offset(x(0f), midY - line / 2), Size(x(shown) - x(0f), line), radius)
        val markWidth = 1.5.dp.toPx()
        val markHeight = 10.dp.toPx()
        panel.marks.forEach { at ->
            drawRect(mark, Offset(x(at.toFloat()) - markWidth / 2, midY - markHeight / 2), Size(markWidth, markHeight))
        }
        val thumb = Offset(x(shown), midY)
        drawTimeThumb(thumb, TimeBarThumbRadius.toPx())
        val press = finger()
        if (press > 0f) {
            // Le bout du doigt, plus large que le pouce, qui s'en approche en appuyant.
            val tip = TimeBarThumbRadius.toPx() * (1.9f - 0.3f * press)
            drawCircle(fingertip, radius = tip, center = thumb, alpha = 0.16f * press)
            drawCircle(fingertip, radius = tip, center = thumb, alpha = 0.32f * press, style = Stroke(width = 1.5.dp.toPx()))
        }
    }
}
