package com.alertetcl.android.ui.live

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.colorFromHex
import com.alertetcl.android.ui.components.LineBadge
import com.alertetcl.android.ui.components.VehicleProfile
import com.alertetcl.android.ui.components.drawTrackStop
import com.alertetcl.android.ui.components.rememberNow
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.android.ui.cuts.CutNoticeRow
import com.alertetcl.android.ui.lines.linesCardColor
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.design.ApproachTrack
import com.alertetcl.shared.design.JourneyTrack
import com.alertetcl.shared.design.TrackStop
import com.alertetcl.shared.models.ApproachingVehicle
import com.alertetcl.shared.models.LineBoard
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.PassagePhase
import com.alertetcl.shared.models.PassageStatus
import com.alertetcl.shared.models.PassageTexts
import com.alertetcl.shared.models.StopLine
import com.alertetcl.shared.models.StopRow
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleModel
import kotlin.math.PI
import kotlin.math.cos

/** Le temps que met le point du direct à pâlir et à revenir. */
private const val BEAT_MS = 1_800L

/**
 * Une ligne à l'arrêt, en une carte : son badge une seule fois, puis ses sens l'un sous l'autre. Tout vient de [LineBoard]
 * ([com.alertetcl.shared.models.StopBoard]), recalculé chaque seconde avec [nowMs].
 *
 * @param cuts les coupures qui touchent l'arrêt : celle qui vaut pour tous les sens ne se dit qu'une fois, au bas de la carte.
 */
@Composable
internal fun LineBoardCard(
    line: StopLine,
    cuts: List<NetworkCuts.StopCut>,
    nowMs: Long,
    onShowTimetable: (StopRow) -> Unit,
    onLocate: (Vehicle) -> Unit
) {
    Surface(shape = MaterialTheme.shapes.large, color = linesCardColor, modifier = Modifier.fillMaxWidth()) {
        val directions: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                line.rows.forEachIndexed { index, row ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val board = remember(row, cuts, nowMs) { row.board(cuts, nowMs) }
                    DirectionBoard(board, row.noPassage, nowMs, onShowTimetable = { onShowTimetable(row) }, onLocate)
                    line.cut(row, cuts)?.let { Box(Modifier.padding(bottom = 14.dp)) { CutNoticeRow(it, nowMs / 1000) } }
                }
                line.cut(cuts)?.let {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Box(Modifier.padding(vertical = 14.dp)) { CutNoticeRow(it, nowMs / 1000) }
                }
            }
        }
        // Avec un très grand texte, le badge passe au-dessus et laisse toute la largeur
        if (LocalDensity.current.fontScale >= 1.5f) {
            Column(modifier = Modifier.padding(horizontal = 14.dp)) {
                Box(Modifier.padding(top = 14.dp)) { LineBadge(line.line, size = 30.dp) }
                directions(Modifier)
            }
        } else {
            Row(modifier = Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.widthIn(min = 34.dp).padding(top = 12.dp)) { LineBadge(line.line, size = 30.dp) }
                directions(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Un sens de la ligne : où elle va et, en gros à droite, dans combien de temps (délai ou état, jamais une heure passée) ; dessous, la suite,
 * puis le véhicule qui vient quand on l'a reconnu. Toucher le haut ouvre tous ses horaires, toucher le véhicule le montre sur la carte.
 */
@Composable
private fun DirectionBoard(board: LineBoard, noPassage: String, nowMs: Long, onShowTimetable: () -> Unit, onLocate: (Vehicle) -> Unit) {
    val first = board.first
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Voir tous les horaires", onClick = onShowTimetable).padding(vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                buildAnnotatedString {
                    append(board.terminus)
                    // Attaché au dernier mot : il ne commence jamais une ligne
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.outline)) { append("\u00A0›") }
                },
                fontSize = 17.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).alignByBaseline().clearAndSetSemantics { contentDescription = board.terminus }
            )
            first?.let { PassageHeadline(it, nowMs, fontSize = 25.sp, wordSize = 19.sp, Modifier.alignByBaseline()) }
        }
        if (first == null) Text(noPassage, fontSize = 15.sp, color = neutral)
        first?.destinationNote?.let { Text(it, fontSize = 15.sp) }
        val then = PassageTexts.afterwards(board)
        val caption = first?.caption(nowMs)
        if (then != null || caption != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(then.orEmpty(), fontSize = 15.sp, color = neutral, modifier = Modifier.weight(1f))
                caption?.let { Text(it, fontSize = 15.sp, color = neutral, textAlign = TextAlign.End) }
            }
        }
    }
    first?.approach?.let { Approach(it, first.location, board.group.line, nowMs, onLocate) }
}

/**
 * Le gros texte d'un passage : un délai, un mot (« À l'approche », en [wordSize]) ou une heure. Le point vert qui le précède dit que le véhicule
 * est suivi en direct ; un horaire seulement prévu est en gris. Le même rendu sert à la fiche d'arrêt et à la fiche horaire.
 */
@Composable
internal fun PassageHeadline(status: PassageStatus, nowMs: Long, fontSize: TextUnit, wordSize: TextUnit, modifier: Modifier = Modifier) {
    val isLive = status.phase.isLive
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        if (isLive) LiveDot()
        Text(
            status.headline(nowMs), fontSize = if (status.phase == PassagePhase.APPROACHING) wordSize else fontSize, fontWeight = FontWeight.Bold, maxLines = 1,
            color = if (isLive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            style = TextStyle(fontFeatureSettings = "tnum")
        )
    }
}

/** Le point vert du direct. Il bat à une quinzaine d'images par seconde : à soixante, une fiche laissée ouverte occupait le téléphone sans arrêt. */
@Composable
private fun LiveDot() {
    val beat: LongState? = if (rememberReducedMotion()) null else rememberNow(everyMs = 66)
    val pulse = Modifier.graphicsLayer { alpha = beat?.let { 0.675f + 0.325f * cos(it.longValue % BEAT_MS * 2 * PI / BEAT_MS).toFloat() } ?: 1f }
    Box(pulse.size(9.dp).background(Tokens.success, CircleShape))
}

// ── Le véhicule qui vient ────────────────────────────────────────────────

/** Le véhicule sur la voie, et ce qu'on sait de lui ; [location] dit la même chose au lecteur d'écran, avec le nom de l'arrêt. */
@Composable
private fun Approach(approach: ApproachingVehicle, location: String?, line: String, nowMs: Long, onLocate: (Vehicle) -> Unit) {
    val vehicle = approach.vehicle
    Column(
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Voir sur la carte") { onLocate(vehicle) }.padding(bottom = 13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ApproachTrackView(approach.stopsBefore, VehicleModel.of(vehicle), colorFromHex(LineColors.routeStrokeHex(line)))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.weight(1f)) { VehicleStatusLines(approach.remaining, vehicle, nowMs, spokenLead = location) }
            Icon(Icons.Outlined.Map, contentDescription = null, tint = Tokens.accent, modifier = Modifier.size(20.dp))
        }
    }
}

/** La voie qui mène à l'arrêt de l'usager, tout à droite, et le véhicule là où il en est. Il glisse d'un arrêt au suivant. */
@Composable
private fun ApproachTrackView(stopsBefore: Int, model: VehicleModel, lineColor: Color) {
    val background = linesCardColor
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val track = remember(maxWidth, stopsBefore) { ApproachTrack(maxWidth.value.toDouble(), stopsBefore) }
        val front by animateFloatAsState(track.front.toFloat(), tween((JourneyTrack.SLIDE_SECONDS * 1000).toInt()), label = "front")
        Box(Modifier.fillMaxWidth().height(ApproachTrack.HEIGHT.dp).drawBehind { drawApproach(track, front, lineColor, background) }) {
            VehicleProfile(model, Modifier.offset(x = (front - ApproachTrack.VEHICLE_WIDTH).dp))
        }
    }
}

/** Pâle derrière le véhicule dont l'avant est à [front] points du bord, pleine devant lui ; en pointillés là où des arrêts ne sont pas dessinés. */
private fun DrawScope.drawApproach(track: ApproachTrack, front: Float, color: Color, background: Color) {
    val y = size.height - ApproachTrack.AXIS.dp.toPx()
    val thickness = ApproachTrack.RAIL.dp.toPx()
    val passed = color.copy(alpha = JourneyTrack.PASSED.toFloat())
    val middle = (front - ApproachTrack.VEHICLE_WIDTH / 2).dp.toPx()
    val fade = (ApproachTrack.FADE_IN.dp.toPx() / middle).coerceAtMost(1f)
    drawLine(
        Brush.horizontalGradient(0f to color.copy(alpha = 0f), fade to passed, 1f to passed, endX = middle),
        Offset(0f, y), Offset(middle, y), thickness
    )
    val solidFrom = if (track.isCut) track.stops.first().dp.toPx() else middle
    if (track.isCut) {
        val dash = thickness * 0.9f
        drawLine(color, Offset(middle, y), Offset(solidFrom, y), thickness, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)))
    }
    drawLine(color, Offset(solidFrom, y), Offset(track.yours.dp.toPx(), y), thickness)
    for (stop in track.stops) {
        val opacity = if (stop < front) JourneyTrack.PASSED.toFloat() else 1f
        TrackStop.BEFORE_YOURS.run { drawTrackStop(Offset(stop.dp.toPx(), y), size, border, color, background, opacity) }
    }
    TrackStop.YOURS.run { drawTrackStop(Offset(track.yours.dp.toPx(), y), size, border, color, background) }
}

/**
 * Où est un véhicule, [lead], et dessous sa ponctualité et l'âge de sa position quand elle date. Carte d'un passage et bandeau d'un véhicule
 * touché sur la carte. [spokenLead] : ce que le lecteur d'écran dit à la place de [lead].
 */
@Composable
internal fun VehicleStatusLines(lead: String?, vehicle: Vehicle, nowMs: Long, spokenLead: String? = lead) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        lead?.let { Text(it, fontSize = 14.sp, modifier = Modifier.clearAndSetSemantics { contentDescription = spokenLead ?: it }) }
        Punctuality(vehicle, vehicle.stalenessLine(nowMs), fontSize = 14.sp)
    }
}

/** La ponctualité d'un véhicule, en orange seulement quand il s'écarte de l'horaire, puis l'[age] de sa position. */
@Composable
internal fun Punctuality(vehicle: Vehicle, age: String?, fontSize: TextUnit = 15.sp) {
    val style = if (vehicle.isOffSchedule) SpanStyle(Tokens.warning, fontWeight = FontWeight.SemiBold) else SpanStyle(MaterialTheme.colorScheme.onSurface)
    Text(
        buildAnnotatedString {
            withStyle(style) { append(vehicle.delayText) }
            // Une espace insécable : le point ne commence jamais une ligne
            age?.let { append("\u00A0· $it") }
        },
        fontSize = fontSize, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}
