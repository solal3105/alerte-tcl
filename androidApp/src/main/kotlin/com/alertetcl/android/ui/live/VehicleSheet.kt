package com.alertetcl.android.ui.live

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.alertetcl.android.ui.colorFromHex
import com.alertetcl.android.ui.components.LineBadge
import com.alertetcl.android.ui.components.ListedStop
import com.alertetcl.android.ui.components.SheetCloseButton
import com.alertetcl.android.ui.components.SheetHandle
import com.alertetcl.android.ui.components.drawTrackStop
import com.alertetcl.android.ui.components.listedStop
import com.alertetcl.android.ui.components.rememberNow
import com.alertetcl.android.ui.lines.LinesCard
import com.alertetcl.android.ui.lines.linesCardColor
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.android.ui.vehicle3d.LiveVehicleView
import com.alertetcl.shared.design.JourneyTrack
import com.alertetcl.shared.design.TrackStop
import com.alertetcl.shared.models.JourneyStop
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.PositionFreshness
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleJourney
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.models.VehicleTexts
import com.alertetcl.shared.network.untilAnswered
import com.alertetcl.shared.services.BusTrackerService
import com.alertetcl.shared.services.TimetableService
import com.alertetcl.shared.services.WikimediaService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * La fiche d'un véhicule touché sur la carte : où il va et s'il est à l'heure, lui en 3D posé sur sa ligne, entre l'arrêt qu'il a derrière
 * lui et le prochain, la suite de son trajet, puis ce qu'on sait du véhicule (parité iOS VehicleSheet).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VehicleSheet(vehicle: Vehicle, onClose: () -> Unit) {
    val now = rememberNow(1_000)
    // Les heures d'arrivée ne changent qu'à la minute
    val minuteMs by remember { derivedStateOf { now.longValue / 60_000 * 60_000 } }
    val timetable by produceState<LineTimetable?>(null, vehicle.lineName, vehicle.direction) {
        value = null
        value = untilAnswered { TimetableService.shared.findForVehicle(vehicle) }
    }
    val journey = remember(vehicle, timetable, minuteMs) { VehicleJourney.of(vehicle, timetable, minuteMs) }
    val lineColor = colorFromHex(LineColors.routeStrokeHex(vehicle.lineName))
    Box {
        // La poignée et l'en-tête défilent avec le reste : en sautant, le véhicule passe devant
        Box(Modifier.verticalScroll(rememberScrollState())) {
            SheetHandle(Modifier.align(Alignment.TopCenter))
            Column(modifier = Modifier.padding(top = 30.dp, bottom = 24.dp)) {
                Heading(vehicle, now)
                JourneyScene(vehicle, journey, lineColor, minuteMs)
                AnimatedVisibility(visible = journey.terminus != null) { JourneyList(journey, lineColor, minuteMs) }
                vehicle.fleetNumber?.let { AboutVehicle(it) }
            }
        }
        SheetCloseButton(onClose, Modifier.align(Alignment.TopEnd).padding(top = 28.dp, end = 14.dp))
    }
}

/** Sa ligne et où il va, sa ponctualité et l'âge de sa position, relu chaque seconde. */
@Composable
private fun Heading(vehicle: Vehicle, now: LongState) {
    // À droite, la place du bouton « Fermer »
    Column(modifier = Modifier.padding(start = 20.dp, end = 60.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LineBadge(vehicle.lineName, size = 32.dp)
            Text(
                vehicle.destination ?: NetworkCuts.lineName(vehicle.lineName),
                fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 2.dp)
            )
        }
        Punctuality(vehicle, vehicle.ageLine(now.longValue))
        if (vehicle.positionFreshness(now.longValue) == PositionFreshness.STALE) {
            Text(VehicleTexts.STALE, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Où il est ────────────────────────────────────────────────────────────

/** Le véhicule posé sur sa ligne : l'arrêt derrière lui à gauche, celui où il va à droite. Quand il en passe un, la ligne avance sous lui. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun JourneyScene(vehicle: Vehicle, journey: VehicleJourney, lineColor: Color, nowMs: Long) {
    val model = VehicleModel.of(vehicle)
    val background = BottomSheetDefaults.ContainerColor
    val slide = remember { Animatable(0f) }
    // Le trajet dessiné change avec `slide` : sinon, le temps d'une image, la ligne serait déjà arrivée avant d'avancer
    val shown = remember { mutableStateOf(journey) }
    LaunchedEffect(journey) {
        if (journey.follows(shown.value)) slide.snapTo(1f)
        shown.value = journey
        if (slide.value > 0) slide.animateTo(0f, tween((JourneyTrack.SLIDE_SECONDS * 1000).toInt()))
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind { drawJourney(JourneyTrack(size.width.toDp().value.toDouble(), shown.value, slide.value.toDouble()), lineColor, background) }
            .padding(top = JourneyTrack.ABOVE.dp, bottom = (JourneyTrack.RAIL - JourneyTrack.SUNK).dp)
    ) { LiveVehicleView(model, vehicle.lineName, vehicle.destination) }
    AnimatedContent(
        journey,
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        contentKey = { it.last to it.next?.name },
        modifier = Modifier.padding(start = JourneyTrack.MARGIN.dp, end = JourneyTrack.MARGIN.dp, top = JourneyTrack.BELOW.dp)
    ) { stops ->
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            // Celui d'où il va partir se lit comme un arrêt à venir
            val lastColor = MaterialTheme.colorScheme.run { if (stops.hasLeft(nowMs)) onSurfaceVariant else onSurface }
            StopLabel(stops.lastTitle(nowMs), stops.last, lastColor, TextAlign.Start, Modifier.weight(1f))
            stops.next?.let { StopLabel(stops.nextTitle(nowMs), it.name, MaterialTheme.colorScheme.onSurface, TextAlign.End, Modifier.weight(1f)) }
        }
    }
}

/** Un arrêt de la scène, sous son anneau ; sans [name], sa place reste vide. */
@Composable
private fun StopLabel(title: String, name: String?, color: Color, align: TextAlign, modifier: Modifier) {
    Column(modifier) {
        if (name == null) return@Column
        Text(title, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = align, modifier = Modifier.fillMaxWidth())
        Text(name, fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = color, textAlign = align, modifier = Modifier.fillMaxWidth())
    }
}

/** La ligne de [track], sur le bas du dessin : pâle derrière le véhicule, pleine devant ; le passage de l'une à l'autre se fait sous lui. */
private fun DrawScope.drawJourney(track: JourneyTrack, color: Color, background: Color) {
    val thickness = JourneyTrack.RAIL.dp.toPx()
    val y = size.height - thickness / 2
    val passed = color.copy(alpha = JourneyTrack.PASSED.toFloat())
    val ahead = if (track.fadesAhead) arrayOf(0.75f to color, 1f to color.copy(alpha = 0f)) else arrayOf(1f to color)
    drawLine(
        Brush.horizontalGradient(0f to passed, 0.46f to passed, 0.54f to color, *ahead, endX = size.width),
        Offset(track.start.dp.toPx(), y), Offset(track.end.dp.toPx(), y), thickness
    )
    for (ring in track.rings) drawTrackStop(Offset(ring.x.dp.toPx(), y), ring.size, ring.border, color, background, ring.opacity.toFloat())
}

// ── Où il va ─────────────────────────────────────────────────────────────

/** La suite de son trajet, jusqu'au bout de sa course ; quand il reste beaucoup d'arrêts, ceux du milieu sont repliés. */
@Composable
private fun JourneyList(journey: VehicleJourney, lineColor: Color, nowMs: Long) {
    var isUnfolded by remember { mutableStateOf(false) }
    Column {
        SheetSection(VehicleJourney.THEN, VehicleJourney.ESTIMATED)
        LinesCard {
            for (stop in journey.nearest) JourneyRow(stop, TrackStop.LISTED, lineColor, nowMs)
            if (isUnfolded) for (stop in journey.folded) JourneyRow(stop, TrackStop.LISTED, lineColor, nowMs)
            else if (journey.folded.isNotEmpty()) JourneyRow(null, lineColor, Modifier.clickable { isUnfolded = true }) {
                Text(journey.foldedTitle, fontSize = 16.sp, color = Tokens.accent)
            }
            journey.terminus?.let { JourneyRow(it, TrackStop.LISTED_END, lineColor, nowMs) }
        }
    }
}

@Composable
private fun JourneyRow(stop: JourneyStop, kind: TrackStop, lineColor: Color, nowMs: Long) {
    JourneyRow(kind, lineColor) {
        Text(
            stop.name, fontSize = 16.sp, fontWeight = if (kind == TrackStop.LISTED_END) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f).padding(vertical = 4.dp)
        )
        stop.time(nowMs)?.let { Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun JourneyRow(kind: TrackStop?, lineColor: Color, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.padding(horizontal = 14.dp).listedStop(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ListedStop(kind, lineColor, linesCardColor, comesFrom = true, goesOn = kind != TrackStop.LISTED_END)
        content()
    }
}

// ── Le véhicule ──────────────────────────────────────────────────────────

/** Son modèle, son numéro de parc et ses photos, à mesure que les deux sites qui les donnent répondent. */
@Composable
private fun AboutVehicle(fleetNumber: String) {
    var model by remember(fleetNumber) { mutableStateOf<String?>(null) }
    var photos by remember(fleetNumber) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(fleetNumber) {
        model = BusTrackerService.shared.fetchVehicleModel(fleetNumber)
        photos = model?.let { WikimediaService.shared.fetchPhotoUrls(it) }
    }
    val neutral = MaterialTheme.colorScheme.onSurfaceVariant
    SheetSection(VehicleTexts.ABOUT)
    LinesCard {
        Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            model?.let { Text(it, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
            Text(VehicleTexts.fleetNumber(fleetNumber), fontSize = 15.sp, color = neutral)
        }
        photos?.let { urls ->
            if (urls.isEmpty()) PhotosLink(WikimediaService.otherPhotosUrl(model.orEmpty())) else Photos(urls)
            Text(
                VehicleTexts.sources(hasPhotos = urls.isNotEmpty()), fontSize = 12.sp, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 13.dp)
            )
        }
    }
}

@Composable
private fun PhotosLink(url: String) {
    val uriHandler = LocalUriHandler.current
    Text(
        VehicleTexts.PHOTOS, fontSize = 15.sp, color = Tokens.accent,
        // Un téléphone sans navigateur ne sait pas ouvrir un lien
        modifier = Modifier.fillMaxWidth().clickable { runCatching { uriHandler.openUri(url) } }.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp)
    )
}

/** Les photos sur une bande ; en toucher une la montre en grand. */
@Composable
private fun Photos(urls: List<String>) {
    var opened by remember { mutableStateOf<String?>(null) }
    LazyRow(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(urls) { url ->
            WikimediaPhoto(url, ContentScale.Crop, Modifier.size(180.dp, 112.dp).clip(RoundedCornerShape(10.dp)).background(Tokens.neutralFill).clickable { opened = url })
        }
    }
    opened?.let { url ->
        Dialog(onDismissRequest = { opened = null }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black).clickable { opened = null }) {
                WikimediaPhoto(url, ContentScale.Fit, Modifier.fillMaxSize())
                SheetCloseButton(onClose = { opened = null }, Modifier.align(Alignment.TopEnd).padding(16.dp))
            }
        }
    }
}

/** Une photo de Wikimedia, demandée par le client réseau du module partagé : Coil n'en reçoit rien sur Android. */
@Composable
private fun WikimediaPhoto(url: String, contentScale: ContentScale, modifier: Modifier) {
    var isMissing by remember(url) { mutableStateOf(false) }
    val photo by produceState<ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.IO) {
            WikimediaService.shared.fetchImageBytes(url)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }
        isMissing = value == null
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        photo?.let { Image(it, contentDescription = VehicleTexts.PHOTOS, contentScale = contentScale, modifier = Modifier.fillMaxSize()) }
            ?: if (isMissing) Icon(Icons.Filled.BrokenImage, contentDescription = VehicleTexts.PHOTOS, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            else CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

/** Le titre d'une partie de la fiche, et ce que vaut ce qu'elle dit. */
@Composable
private fun SheetSection(title: String, note: String? = null) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
        Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = color, modifier = Modifier.weight(1f))
        note?.let { Text(it, fontSize = 14.sp, color = color) }
    }
}
