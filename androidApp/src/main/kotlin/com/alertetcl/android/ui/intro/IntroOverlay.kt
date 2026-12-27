package com.alertetcl.android.ui.intro

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.alertetcl.android.notifications.rememberNotificationRequest
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.android.ui.lines.rememberFollowedLines
import com.alertetcl.android.ui.lines.rememberLineFollowing
import com.alertetcl.android.ui.lines.rememberSubscriptions
import com.alertetcl.android.ui.map.LOCATION_PERMISSIONS
import com.alertetcl.android.ui.map.MapCircleFab
import com.alertetcl.shared.design.WelcomeStage
import com.alertetcl.shared.models.IntroProgress
import com.alertetcl.shared.models.IntroStep
import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.services.LineMappingService
import com.alertetcl.shared.services.TimetableService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * L'accueil ([com.alertetcl.shared.models.Intro]) : l'icône de l'application s'ouvre et son tram en sort ; dans une
 * carte en bas de l'écran, on fait connaissance, on choisit les lignes à suivre, puis on donne sa position ou non. À la fin,
 * tout le monde s'en va et la vraie carte apparaît (parité iOS IntroView.swift, règles dans DESIGN.md).
 *
 * @param onLastStep la dernière étape est à l'écran, et rien n'y bouge plus : la carte peut se charger dessous.
 */
@Composable
fun IntroOverlay(steps: List<IntroStep>, onLastStep: () -> Unit, onFinish: () -> Unit) {
    val isStill = rememberReducedMotion()
    var progress by remember { mutableStateOf(IntroProgress(steps)) }
    var isOpen by remember { mutableStateOf(false) }
    var cardHeight by remember { mutableIntStateOf(0) }

    // Les lignes du réseau se chargent pendant la première page : la suivante les montre aussitôt
    LaunchedEffect(Unit) { runCatching { TimetableService.shared.fetchIndex() } }
    // Et leurs codes : au premier lancement, les véhicules les attendraient pour se montrer
    LaunchedEffect(Unit) { runCatching { LineMappingService.shared.loadMapping() } }
    LaunchedEffect(isOpen && progress.isLast, progress.isOver) {
        if (!progress.isOver) {
            if (!isOpen || !progress.isLast) return@LaunchedEffect
            delay(900)
        }
        onLastStep()
    }
    // La carte se découvre par un disque qui grandit, comme l'icône au début
    val hole = remember { Animatable(0f) }
    LaunchedEffect(progress.isOver) {
        if (!progress.isOver) return@LaunchedEffect
        if (!isStill) {
            delay((WelcomeStage.MAP_OPENS_AFTER * 1000).toLong())
            hole.animateTo(1f, tween((WelcomeStage.MAP_OPENS_IN * 1000).toInt(), easing = FastOutSlowInEasing))
        }
        onFinish()
    }

    // Sans effet si l'étape n'est plus à l'écran, comme après deux touchers
    fun finish(step: IntroStep, isLocated: Boolean = false) = when {
        step != progress.step || progress.isOver -> Unit
        progress.isLast -> progress = progress.ending(isLocated)
        else -> progress = progress.next()
    }
    val askNotifications = rememberNotificationRequest { finish(IntroStep.LINES) }
    val askPosition = rememberLauncherForActivityResult(RequestMultiplePermissions()) { answers -> finish(IntroStep.POSITION, isLocated = answers.any { it.value }) }
    BackHandler(enabled = progress.canGoBack) { progress = progress.back() }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            // La carte qui se charge dessous ne reçoit rien
            .pointerInput(Unit) { detectTapGestures {} }
            .graphicsLayer { compositingStrategy = if (progress.isOver) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
            .drawWithContent {
                drawContent()
                // La carte occupe tout l'écran : notre position est en son milieu
                if (hole.value > 0f) drawCircle(Color.Black, hole.value * center.getDistance(), center, blendMode = BlendMode.Clear)
            }
            .background(MaterialTheme.colorScheme.background)
    ) {
        val height = maxHeight.value.toDouble()
        val statusBar = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        // La première image ne connaît pas encore cette hauteur ; l'icône, fermée, n'en dépend pas
        val card = with(LocalDensity.current) { cardHeight.toDp() }
        IntroScene(
            progress.cast, progress.shot(maxWidth.value.toDouble(), height, statusBar.value.toDouble(), card.value.toDouble(), mapCenter = height / 2), isStill,
            onOpen = { isOpen = true }, onPainted = { progress = progress.welcoming(it) }, onGone = { progress = progress.without(it) }
        )
        if (progress.canGoBack) {
            Box(Modifier.statusBarsPadding().padding(start = 16.dp, top = 4.dp)) {
                MapCircleFab(Icons.AutoMirrored.Filled.ArrowBack, "Retour") { progress = progress.back() }
            }
        }
        val below by animateFloatAsState(if (isOpen && !progress.isOver) 0f else 1.05f, tween(550, easing = SETTLING), label = "carte")
        Surface(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { translationY = below * size.height },
            shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp
        ) {
            AnimatedContent(
                progress.step, contentAlignment = Alignment.TopCenter, label = "étape",
                transitionSpec = { fadeIn(tween(220, delayMillis = 90)) togetherWith fadeOut(tween(110)) using SizeTransform { _, _ -> tween(520, easing = SETTLING) } }
            ) { step ->
                val measured = Modifier.fillMaxWidth().onSizeChanged { if (step == progress.step) cardHeight = it.height }
                if (step == IntroStep.LINES) {
                    LinesCard(measured.height(IntroProgress.linesCardHeight(height).dp), onDone = askNotifications, onSkip = { finish(step) }) { line, isChosen, network ->
                        progress = progress.choosing(line, isChosen, network)
                    }
                } else IntroCard(
                    step, followsLines = false, onSkip = { finish(step) }, modifier = measured.heightIn(max = IntroProgress.tallestCard(height).dp),
                    onMain = { if (step == IntroStep.POSITION) askPosition.launch(LOCATION_PERMISSIONS) else finish(step) }
                ) {
                    // Très grande taille de texte : le texte défile et les boutons restent à l'écran
                    IntroText(step, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
                }
            }
        }
    }
}

/** L'étape des lignes : chacune est suivie dès qu'on la touche, et les notifications sont demandées une fois le choix fait. */
@Composable
private fun LinesCard(modifier: Modifier, onDone: () -> Unit, onSkip: () -> Unit, onChoose: (String, Boolean, TimetableIndex?) -> Unit) {
    var network by remember { mutableStateOf(TimetableService.shared.currentIndex) }
    var attempt by remember { mutableIntStateOf(0) }
    var hasFailed by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) {
        hasFailed = false
        try {
            network = TimetableService.shared.fetchIndex()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            hasFailed = true
        }
    }
    val following = rememberLineFollowing()
    val followed = rememberFollowedLines(rememberSubscriptions())
    IntroCard(IntroStep.LINES, followsLines = followed.isNotEmpty(), onDone, onSkip, modifier) {
        IntroLines(
            network, hasFailed, isFollowed = { it in followed }, onRetry = { attempt++ }, modifier = Modifier.weight(1f),
            onToggle = { line, isChosen ->
                if (isChosen) following.follow(line) else following.unfollow(line)
                onChoose(line, isChosen, network)
            }
        )
    }
}

private val SETTLING = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
