package com.alertetcl.android.ui.intro

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.alertetcl.android.R
import com.alertetcl.android.ui.colorFromHex
import com.alertetcl.android.ui.vehicle3d.VehicleCanvas
import com.alertetcl.android.ui.vehicle3d.rememberVehicleCanvas
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.ThemedColor
import com.alertetcl.shared.models.IntroProgress
import com.alertetcl.shared.vehicle3d.IconBackdrop
import com.alertetcl.shared.vehicle3d.StageArea
import com.alertetcl.shared.vehicle3d.WelcomeCast
import com.alertetcl.shared.vehicle3d.WelcomeStage
import com.alertetcl.shared.vehicle3d.WelcomeVehicle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.roundToInt

/**
 * La scène de l'accueil : l'icône de l'application, dont le tram se réveille en 3D et dont le disque s'ouvre jusqu'à remplir
 * l'écran, puis les véhicules des lignes choisies. Tout vient de [WelcomeStage] (module partagé).
 *
 * @param onOpen l'icône s'ouvre : la carte du bas peut monter.
 * @param onGone ce véhicule est sorti de l'image.
 */
@Composable
internal fun IntroScene(progress: IntroProgress, area: StageArea, isStill: Boolean, onOpen: () -> Unit, onGone: (Int) -> Unit) {
    val stage = remember { WelcomeStage(progress.step, area, startsInIcon = true, isStill = isStill) }
    var isInIcon by remember { mutableStateOf(!isStill) }
    LaunchedEffect(isInIcon) {
        if (isInIcon) return@LaunchedEffect
        stage.open(clock())
        if (!isStill) delay((WelcomeStage.OPENS_AFTER * 1000).toLong())
        onOpen()
    }

    var now by remember { mutableDoubleStateOf(clock()) }
    LaunchedEffect(progress.step, area) {
        stage.show(progress.step, area, clock())
        do withFrameNanos { now = it / 1e9 } while (!stage.isSettled(now))
    }
    val isNight = isSystemInDarkTheme()
    val shadow = ImageBitmap.imageResource(R.drawable.icone_ombre)
    Canvas(Modifier.fillMaxSize()) { drawBackdrop(stage.backdrop(now), shadow, night = if (isNight) stage.opening(now).toFloat() else 0f) }

    progress.cast.members.forEach { member ->
        key(member.id) { StagedVehicle(member, stage, Modifier.fillMaxWidth().height(area.canvasHeight.dp), onReady = { isInIcon = false }, onGone = { onGone(member.id) }) }
    }

    // L'icône telle qu'on la touche sur le téléphone, jusqu'à la première image du même tram en 3D
    val iconAlpha by animateFloatAsState(if (isInIcon) 1f else 0f, tween(120), label = "icône")
    if (iconAlpha > 0f) {
        val icon = IconBackdrop(area.width, area.height)
        Image(
            ImageBitmap.imageResource(R.drawable.icone_accueil), contentDescription = null,
            modifier = Modifier.offset((icon.centerX - icon.size / 2).dp, (icon.centerY - icon.size / 2).dp).size(icon.size.dp).alpha(iconAlpha)
        )
    }
}

/** Un véhicule de la scène : il change de girouette ou s'en va quand [member] le dit, et réagit quand on le touche. */
@Composable
private fun StagedVehicle(member: WelcomeCast.Member, stage: WelcomeStage, modifier: Modifier, onReady: () -> Unit, onGone: () -> Unit) {
    // Lu quand le modèle est chargé : la ligne a pu changer entre-temps
    val latest by rememberUpdatedState(member)
    val canvas = rememberVehicleCanvas(member.vehicle.model) { model ->
        WelcomeVehicle(model, latest.vehicle, latest.entrance, stage).apply { if (latest.isLeaving) leave() }
    }
    LaunchedEffect(member.vehicle) { canvas.act { it.follow(member.vehicle.line, member.vehicle.destination) } }
    LaunchedEffect(member.isLeaving) {
        if (!member.isLeaving) return@LaunchedEffect
        canvas.act { it.leave() }
        delay((WelcomeVehicle.GONE_AFTER * 1000).toLong())
        onGone()
    }
    LaunchedEffect(canvas) {
        // L'icône attend un téléphone lent ; celui qui ne sait pas dessiner la 3D passe tout de suite à la suite
        withTimeoutOrNull(8_000) { snapshotFlow { canvas.isShown || canvas.hasFailed }.first { it } }
        onReady()
    }
    Box(modifier.pointerInput(canvas) { detectTapGestures { canvas.act { it.touch() } } }) {
        VehicleCanvas(canvas, Modifier.fillMaxSize())
    }
}

/** Le disque vert de l'icône, son anneau, son secteur bleu et l'ombre peinte sous le tram ; [night] va de 0 à 1. */
private fun DrawScope.drawBackdrop(disc: IconBackdrop.Disc, shadow: ImageBitmap, night: Float) {
    val center = Offset(disc.x.dp.toPx(), disc.y.dp.toPx())
    val radius = disc.radius.dp.toPx()
    val ringRadius = disc.ringRadius.dp.toPx()

    val (top, middle, bottom) = AppColors.iconGreen.map { it.at(night) }
    drawCircle(Brush.verticalGradient(0f to top, 0.45f to middle, 1f to bottom, startY = center.y - radius, endY = center.y + radius), ringRadius, center)

    val tip = Offset(disc.tipX.dp.toPx(), disc.tipY.dp.toPx())
    val sector = Path().apply {
        moveTo(tip.x, tip.y)
        arcTo(Rect(center, ringRadius), disc.sectorStart.toFloat(), disc.sectorSweep.toFloat(), forceMoveTo = false)
        close()
    }
    val (inner, outer) = AppColors.iconBlue.map { it.at(night) }
    drawPath(sector, Brush.radialGradient(0.53f to inner, 1f to outer, center = tip, radius = 1.428f * radius))
    drawCircle(Color.White, (radius + ringRadius) / 2, center, alpha = 0.62f * (1 - 0.9f * night), style = Stroke(ringRadius - radius))

    if (disc.shadow > 0) clipPath(Path().apply { addOval(Rect(center, radius)) }) {
        val side = (2 * radius).roundToInt()
        drawImage(shadow, dstOffset = IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt()), dstSize = IntSize(side, side), alpha = disc.shadow.toFloat())
    }
}

private fun ThemedColor.at(night: Float): Color = lerp(colorFromHex(light), colorFromHex(dark), night)

/** L'instant présent, dans la même horloge que les images ([withFrameNanos]) et que la 3D. */
private fun clock(): Double = System.nanoTime() / 1e9
