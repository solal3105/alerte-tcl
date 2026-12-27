package com.alertetcl.android.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DirectionsBoat
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Subway
import androidx.compose.material.icons.filled.Tram
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.colorFromHex
import com.alertetcl.android.ui.components.LineBadge
import com.alertetcl.android.ui.components.VehicleProfile
import com.alertetcl.android.ui.components.rememberNow
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.models.LineBoard
import com.alertetcl.android.ui.cuts.CutNoticeRow
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.PassagePhase
import com.alertetcl.shared.models.PassageStatus
import com.alertetcl.shared.models.PassageTexts
import com.alertetcl.shared.models.TransportMode
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.models.VehicleType
import kotlin.math.PI
import kotlin.math.cos

/** Nombre d'arrêts dessinés au plus sur la mini-ligne ; au-delà, elle commence par « … ». */
private const val MINI_LINE_STOPS = 3

/** Le temps que met le point du direct à pâlir et à revenir. */
private const val BEAT_MS = 1_800L

internal fun vehicleTypeIcon(type: VehicleType): ImageVector = when (type) {
    VehicleType.BUS, VehicleType.TROLLEY -> Icons.Filled.DirectionsBus
    VehicleType.TRAM, VehicleType.FUNICULAR -> Icons.Filled.Tram
    VehicleType.METRO -> Icons.Filled.Subway
    VehicleType.NAVIGONE -> Icons.Filled.DirectionsBoat
}

/**
 * Un sens d'une ligne à l'arrêt, en une carte : le prochain passage en gros (délai ou état, jamais une
 * heure passée), où est le véhicule sur une mini-ligne, puis « Ensuite … · dernier … ». Tout vient de
 * [LineBoard] ([com.alertetcl.shared.models.StopBoard]) recalculé chaque seconde avec [nowMs].
 */
@Composable
internal fun LineBoardCard(
    board: LineBoard,
    nowMs: Long,
    /** Ce qui s'écrit quand aucun passage n'est à montrer. */
    noPassage: String,
    onLocate: (PassageStatus) -> Unit,
    onShowOnMap: () -> Unit,
    onShowTimetable: () -> Unit,
    /** La ligne ne passe pas ici dans ce sens, maintenant ou plus tard aujourd'hui. */
    cut: NetworkCuts.StopCut? = null
) {
    val group = board.group
    val first = board.first
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LineBadge(group.line, size = 30.dp)
                Text(board.terminus, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TransportMode.detectFromLine(group.line).showOnMapLabel?.let { label ->
                    IconButton(onClick = onShowOnMap) { Icon(Icons.Filled.Map, label, tint = Tokens.accent, modifier = Modifier.size(20.dp)) }
                }
                IconButton(onClick = onShowTimetable) { Icon(Icons.Filled.CalendarMonth, "Tous les horaires", tint = Tokens.accent, modifier = Modifier.size(20.dp)) }
            }
            Column(modifier = Modifier.padding(end = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (first == null) {
                    Text(noPassage, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    return@Column
                }
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PassageHeadline(first, nowMs, fontSize = 28.sp)
                    PassageTexts.headlineDetail(board, nowMs)?.let { detail ->
                        Text(detail, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2,
                            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp))
                    }
                }
                first.approach?.let { approach ->
                    Column(
                        modifier = Modifier.fillMaxWidth().clickable { onLocate(first) }.padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiniLine(
                            stopsBefore = approach.stopsBefore,
                            lineColor = colorFromHex(LineColors.backgroundHex(group.line)),
                            vehicle = VehicleModel.of(approach.vehicle)
                        )
                        VehicleStatusLines(first.location, approach.vehicle, nowMs)
                    }
                }
                PassageTexts.thenLine(board)?.let {
                    Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            cut?.let {
                HorizontalDivider(modifier = Modifier.padding(end = 10.dp, top = 4.dp, bottom = 4.dp))
                Box(modifier = Modifier.padding(end = 10.dp)) { CutNoticeRow(it, nowMs / 1000) }
            }
        }
    }
}

/**
 * Le gros texte d'un passage précédé de sa source : point vert qui pulse pour le direct, horloge grise
 * pour l'horaire prévu. Le même rendu sert à la fiche d'arrêt et à la fiche horaire.
 */
@Composable
internal fun PassageHeadline(status: PassageStatus, nowMs: Long, fontSize: TextUnit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (status.phase.isLive) LiveDot() else Icon(
            Icons.Outlined.Schedule, "Horaire prévu", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp)
        )
        Text(
            status.headline(nowMs), fontSize = fontSize, fontWeight = FontWeight.Bold, maxLines = 1,
            color = if (status.phase.isLive) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Une phrase sur un véhicule, [lead] (où il est) puis sa ponctualité, en orange seulement quand il
 * s'écarte de l'horaire ; dessous, en gris, l'âge de sa position quand elle date. Carte d'un passage
 * et bandeau d'un véhicule touché sur la carte.
 */
@Composable
internal fun VehicleStatusLines(lead: String?, vehicle: Vehicle, nowMs: Long) {
    val deviates = vehicle.isOffSchedule
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    val warning = Tokens.warning
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            buildAnnotatedString {
                // Une espace insécable : le point ne commence jamais une ligne
                lead?.let { append(it); append("\u00A0· ") }
                withStyle(SpanStyle(color = if (deviates) warning else neutral, fontWeight = if (deviates) FontWeight.SemiBold else FontWeight.Normal)) {
                    append(vehicle.delayText)
                }
            },
            fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface, maxLines = 2
        )
        vehicle.stalenessLine(nowMs)?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.outline) }
    }
}

/** Le point vert du direct. Il bat à une quinzaine d'images par seconde : à soixante, une fiche laissée ouverte occupait le téléphone sans arrêt. */
@Composable
private fun LiveDot() {
    val beat: LongState? = if (rememberReducedMotion()) null else rememberNow(everyMs = 66)
    val pulse = Modifier.graphicsLayer { alpha = beat?.let { 0.675f + 0.325f * cos(it.longValue % BEAT_MS * 2 * PI / BEAT_MS).toFloat() } ?: 1f }
    Box(pulse.size(9.dp).background(Tokens.success, CircleShape))
}

/**
 * Où est le véhicule : les derniers arrêts avant celui de l'usager (le plus gros, à droite), le
 * véhicule devant le prochain qu'il dessert.
 */
@Composable
private fun MiniLine(stopsBefore: Int, lineColor: Color, vehicle: VehicleModel) {
    val shown = minOf(stopsBefore, MINI_LINE_STOPS)
    Row(modifier = Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        if (stopsBefore > MINI_LINE_STOPS) Text("…", color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(end = 4.dp))
        VehicleProfile(vehicle, width = 50.dp, height = 32.dp)
        repeat(shown) {
            Segment(lineColor)
            Box(Modifier.size(9.dp).border(2.dp, lineColor, CircleShape))
        }
        Segment(lineColor)
        Box(Modifier.size(14.dp).background(lineColor, CircleShape).padding(3.dp).background(MaterialTheme.colorScheme.surfaceContainer, CircleShape))
    }
}

@Composable
private fun RowScope.Segment(color: Color) {
    Box(Modifier.weight(1f).height(3.dp).background(color.copy(alpha = 0.45f)))
}
