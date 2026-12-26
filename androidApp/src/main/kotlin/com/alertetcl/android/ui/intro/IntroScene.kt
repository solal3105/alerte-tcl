package com.alertetcl.android.ui.intro

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector3D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateValueAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.alertetcl.android.R
import com.alertetcl.android.ui.colorFromHex
import com.alertetcl.android.ui.components.largeDrawing
import com.alertetcl.android.ui.film.FilmView
import com.alertetcl.android.ui.vehicle3d.StillPainter
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.Film
import com.alertetcl.shared.design.IconBackdrop
import com.alertetcl.shared.design.PictureFrame
import com.alertetcl.shared.design.PicturePose
import com.alertetcl.shared.design.Placement
import com.alertetcl.shared.design.StageShot
import com.alertetcl.shared.design.ThemedColor
import com.alertetcl.shared.design.WelcomeFace
import com.alertetcl.shared.design.WelcomeMove
import com.alertetcl.shared.design.WelcomePicture
import com.alertetcl.shared.design.WelcomePin
import com.alertetcl.shared.design.WelcomeStage
import com.alertetcl.shared.models.IntroEnding
import com.alertetcl.shared.models.IntroVehicle
import com.alertetcl.shared.models.WelcomeCast
import com.alertetcl.shared.models.WelcomeCast.Role
import com.alertetcl.shared.vehicle3d.StageLight
import com.alertetcl.shared.vehicle3d.StillVehicle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

/**
 * La scène de l'accueil : l'icône de l'application, dont le tram se réveille et dont le disque s'ouvre jusqu'à remplir
 * l'écran, puis les véhicules des lignes choisies et le repère de position. Aucune 3D ne tourne : le tram est un film, les
 * autres sont des images que l'on déplace. Les places et les mouvements viennent du module partagé ([StageShot],
 * [WelcomeMove]). Parité iOS IntroScene.
 *
 * @param onOpen l'icône s'ouvre : la carte du bas peut monter.
 * @param onPainted les images de ce véhicule sont peintes.
 * @param onGone ce véhicule est sorti de l'image.
 */
@Composable
internal fun IntroScene(cast: WelcomeCast, shot: StageShot, isStill: Boolean, onOpen: () -> Unit, onPainted: (Int) -> Unit, onGone: (Int) -> Unit) {
    val icon = remember(shot.area.width, shot.area.height) { IconBackdrop(shot.area.width, shot.area.height) }
    var isAwake by remember { mutableStateOf(isStill) }
    var isOpen by remember { mutableStateOf(isStill) }
    val opening = remember { Animatable(if (isStill) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!isStill) {
            // Un téléphone qui ne lit pas le film garde son image fixe, et passe à la suite
            withTimeoutOrNull(WelcomeStage.WAITS_FOR_FILM.seconds) { snapshotFlow { isAwake }.first { it } }
            delay(WelcomeStage.OPENS_AFTER.seconds)
        }
        isOpen = true
        onOpen()
        opening.animateTo(1f, tween((WelcomeStage.OPENS_IN * 1000).roundToInt(), easing = SMOOTH))
    }

    val tipY by animateFloatAsState(shot.tipY.toFloat(), if (isStill) snap() else spring(1f, STIFFNESS), label = "secteur")
    val isNight = isSystemInDarkTheme()
    val shadow = ImageBitmap.imageResource(R.drawable.icone_ombre)
    Canvas(Modifier.fillMaxSize()) { drawBackdrop(icon.disc(opening.value.toDouble(), tipY.toDouble()), shadow, night = if (isNight) opening.value else 0f) }

    val painter = remember { StillPainter() }
    DisposableEffect(painter) { onDispose { painter.close() } }
    cast.members.forEach { member ->
        key(member.id) {
            when (val picture = member.picture(isStill)) {
                WelcomePicture.FILM -> StagedTram(member, shot, if (isOpen) shot.vehicle(picture) else icon.tram, onAwake = { isAwake = true }, onGone = { onGone(member.id) })
                WelcomePicture.DRAWING -> StagedDrawing(member, shot, isStill, painter, onPainted = { onPainted(member.id) }, onGone = { onGone(member.id) })
            }
        }
    }
    cast.leader?.let { StagedPin(shot, it.picture(isStill), isStill) }
}

/** Le tram de l'icône : son film. Il n'a pas de girouette : quand sa ligne est choisie, il se réjouit seulement. */
@Composable
private fun StagedTram(member: WelcomeCast.Member, shot: StageShot, target: Placement, onAwake: () -> Unit, onGone: () -> Unit) {
    val place by animatedPlacement(target, isStill = false)
    val performer = rememberPerformer()
    LaunchedEffect(member.vehicle) { if (member.vehicle.line.isNotEmpty()) performer.enjoy() }
    PlayVehicle(performer, member, shot, isStill = false, onGone)
    FilmView(
        Film.WELCOME, onShown = onAwake,
        modifier = Modifier.staged(WelcomePicture.FILM.frame, { place }, { performer.pose }).pointerInput(performer) { detectTapGestures { performer.enjoy() } }
    )
}

/** Le véhicule d'une ligne choisie : il arrive quand ses images sont peintes, puis change de girouette ou s'en va quand [member] le dit. */
@Composable
private fun StagedDrawing(member: WelcomeCast.Member, shot: StageShot, isStill: Boolean, painter: StillPainter, onPainted: () -> Unit, onGone: () -> Unit) {
    val portraits by rememberPortraits(member.vehicle, painter)
    val place by animatedPlacement(shot.vehicle(WelcomePicture.DRAWING), isStill)
    val performer = rememberPerformer(isDriving = true)
    var isHere by remember { mutableStateOf(false) }
    LaunchedEffect(portraits) {
        if (portraits.isEmpty() || member.role == Role.LEAVING) return@LaunchedEffect
        if (!isStill) if (isHere) performer.enjoy() else performer.arrive(shot)
        isHere = true
        onPainted()
    }
    PlayVehicle(performer, member, shot, isStill, onGone)
    if (!isHere) return
    Canvas(Modifier.staged(WelcomePicture.DRAWING.frame, { place }, { performer.pose }).pointerInput(performer) { detectTapGestures { if (!isStill) performer.enjoy() } }) {
        drawPicture(portraits.getOrElse(performer.face.ordinal) { portraits.first() })
    }
}

/** Ce que tous les véhicules font : cligner des yeux, fêter la position qu'on vient de donner, et s'en aller. */
@Composable
private fun PlayVehicle(performer: Performer, member: WelcomeCast.Member, shot: StageShot, isStill: Boolean, onGone: () -> Unit) {
    val isLeaving = member.role == Role.LEAVING
    LaunchedEffect(isLeaving, shot.ending) {
        when {
            isLeaving && isStill -> onGone()
            isLeaving -> performer.leave(member.picture(isStill = false), onGone)
            shot.ending == IntroEnding.LOCATED && !isStill -> performer.enjoy()
        }
    }
    if (!isStill) LaunchedEffect(performer.joys) { performer.live() }
}

/** Le repère de position : il tombe à côté du véhicule et bondit en attendant la réponse, puis s'enfonce là où la carte s'ouvre, ou disparaît. */
@Composable
private fun StagedPin(shot: StageShot, picture: WelcomePicture, isStill: Boolean) {
    val performer = rememberPerformer()
    var isHere by remember { mutableStateOf(false) }
    LaunchedEffect(shot.hasPin, shot.ending) {
        when {
            isStill -> isHere = shot.hasPin
            shot.ending == IntroEnding.LOCATED -> performer.play(WelcomeMove.PIN_SINKS)
            shot.hasPin && shot.ending == null -> {
                performer.play(WelcomeMove.pinFall(shot, picture)) { performer.play(WelcomeMove.PIN_WAITS, repeats = true) }
                isHere = true
            }
            isHere -> performer.play(WelcomeMove.PIN_LEAVES) { isHere = false }
        }
    }
    if (!isHere) return
    val place by animatedPlacement(shot.pin(picture), isStill)
    val image = ImageBitmap.imageResource(R.drawable.repere)
    Canvas(Modifier.staged(WelcomePin.SHADOW, { place }, { performer.pose.shadow })) {
        val colors = WelcomePin.SHADOW_OPACITIES.map { Color.Black.copy(alpha = it.toFloat()) }
        val middle = Offset(size.width / 2, size.width / 2)
        scale(1f, size.height / size.width, pivot = Offset.Zero) { drawCircle(Brush.radialGradient(colors, middle, middle.x), middle.x, middle) }
    }
    Canvas(Modifier.staged(WelcomePin.PICTURE, { place }, { performer.pose })) { drawPicture(image) }
}

/** Fait jouer ses mouvements à une image de la scène, un à la fois, et passe d'un visage à l'autre. */
private class Performer(private val scope: CoroutineScope, private var isDriving: Boolean) {
    private var current: Job? = null
    private var played by mutableStateOf(PicturePose())
    private val presence = Animatable(1f)

    val pose: PicturePose get() = played.copy(alpha = played.alpha * presence.value)
    var face by mutableStateOf(WelcomeFace.CALM)
        private set

    /** Combien de fois il s'est réjoui. */
    var joys by mutableStateOf(0)
        private set

    fun play(move: WelcomeMove, repeats: Boolean = false, onEnd: () -> Unit = {}) {
        current?.cancel()
        played = move.at(0.0)
        current = scope.launch {
            do {
                val start = withFrameNanos { it }
                do {
                    val elapsed = withFrameNanos { it - start } / 1e9
                    played = move.at(elapsed)
                } while (elapsed < move.duration)
            } while (repeats)
            onEnd()
        }
    }

    fun arrive(shot: StageShot) = play(WelcomeMove.arrival(shot)) { isDriving = false }

    /** Il est content ; pas tant qu'il roule. */
    fun enjoy() {
        if (isDriving) return
        joys++
        play(WelcomeMove.JOY)
    }

    /** Il s'en va ; s'il n'était pas encore arrivé, il s'efface en roulant. */
    fun leave(picture: WelcomePicture, onGone: () -> Unit) {
        if (!isDriving) {
            isDriving = true
            return play(WelcomeMove.departure(picture), onEnd = onGone)
        }
        scope.launch {
            presence.animateTo(0f, tween((WelcomeStage.FADES_IN * 1000).roundToInt()))
            onGone()
        }
    }

    /** Il sourit s'il vient de se réjouir, puis cligne des yeux de temps en temps. */
    suspend fun live() {
        if (joys > 0) show(WelcomeFace.HAPPY, WelcomeFace.JOY)
        while (true) {
            var time = 0.0
            for (blink in WelcomeFace.BLINKS) {
                delay((blink - time).seconds)
                show(WelcomeFace.BLINKING, WelcomeFace.BLINK)
                time = blink + WelcomeFace.BLINK
            }
            delay((WelcomeFace.PERIOD - time).seconds)
        }
    }

    private suspend fun show(face: WelcomeFace, duration: Double) {
        this.face = face
        delay(duration.seconds)
        this.face = WelcomeFace.CALM
    }
}

/** @param isDriving il n'est pas encore arrivé. */
@Composable
private fun rememberPerformer(isDriving: Boolean = false): Performer {
    val scope = rememberCoroutineScope()
    return remember { Performer(scope, isDriving) }
}

/** Les visages de ce véhicule ([WelcomeFace]), sa ligne sur sa girouette ; rien tant qu'ils ne sont pas peints. */
@Composable
private fun rememberPortraits(vehicle: IntroVehicle, painter: StillPainter): State<List<ImageBitmap>> {
    val resources = LocalContext.current.resources
    val width = (StillVehicle.DRAWING_WIDTH * LocalDensity.current.density).roundToInt()
    val light = if (isSystemInDarkTheme()) StageLight.NIGHT else StageLight.DAY
    return produceState(emptyList(), vehicle, light) {
        val painted = suspendCancellableCoroutine { waiting ->
            painter.paint(vehicle.model, { still, renderer ->
                WelcomeFace.entries.map { renderer.picture(still.drawing(vehicle, it, light, width), width, StillVehicle.drawingHeight(width)).asImageBitmap() }
            }) { waiting.resume(it) }
        }
        value = painted ?: listOf(ImageBitmap.imageResource(resources, vehicle.model.largeDrawing))
    }
}

/** Les images glissent vers leur nouvelle place, comme au bout d'un ressort sans rebond. */
@Composable
private fun animatedPlacement(target: Placement, isStill: Boolean): State<Placement> =
    animateValueAsState(target, PLACEMENT, if (isStill) snap() else spring(1f, STIFFNESS), label = "place")

/**
 * Pose une image sur la scène par son point d'appui. Elle est mesurée et dessinée une fois, à [UNIT] pixels par unité ; la
 * carte graphique la déplace ensuite.
 */
private fun Modifier.staged(frame: PictureFrame, place: () -> Placement, pose: () -> PicturePose) = layout { measurable, _ ->
    val picture = measurable.measure(Constraints.fixed((frame.width * UNIT).roundToInt(), (frame.height * UNIT).roundToInt()))
    layout(0, 0) {
        picture.placeWithLayer(0, 0) {
            val (x, y, scale) = place()
            val posed = pose()
            val size = scale * density / UNIT
            transformOrigin = TransformOrigin((frame.baseX / frame.width).toFloat(), (frame.baseY / frame.height).toFloat())
            translationX = ((x + posed.x * scale) * density - frame.baseX * UNIT).toFloat()
            translationY = ((y + posed.y * scale) * density - frame.baseY * UNIT).toFloat()
            scaleX = (size * posed.scaleX).toFloat()
            scaleY = (size * posed.scaleY).toFloat()
            rotationZ = posed.tilt.toFloat()
            alpha = posed.alpha.toFloat()
        }
    }
}

private fun DrawScope.drawPicture(image: ImageBitmap) =
    drawImage(image, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.High)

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

/** Les pixels du film du tram : une image n'est ni réduite puis agrandie, ni floue. */
private const val UNIT = 400.0
private const val STIFFNESS = WelcomeStage.SPRING_STIFFNESS.toFloat()

/** La courbe du module partagé (`smooth`). */
private val SMOOTH = CubicBezierEasing(1 / 3f, 0f, 2 / 3f, 1f)
private val PLACEMENT = TwoWayConverter<Placement, AnimationVector3D>(
    convertToVector = { AnimationVector3D(it.x.toFloat(), it.y.toFloat(), it.scale.toFloat()) },
    convertFromVector = { Placement(it.v1.toDouble(), it.v2.toDouble(), it.v3.toDouble()) }
)
