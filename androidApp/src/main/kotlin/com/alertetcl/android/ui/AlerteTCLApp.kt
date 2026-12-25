package com.alertetcl.android.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Tram
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.alertetcl.android.data.FavoritesStore
import com.alertetcl.android.ui.about.AboutScreen
import com.alertetcl.android.ui.live.LiveMapScreen
import com.alertetcl.android.ui.city.CityScreen
import com.alertetcl.android.ui.components.NewBadge
import com.alertetcl.android.ui.intro.IntroOverlay
import com.alertetcl.android.ui.map.hasLocationPermission
import com.alertetcl.android.ui.velov.VelovScreen
import com.alertetcl.shared.models.Intro
import com.alertetcl.shared.models.NewBadges
import com.alertetcl.shared.services.VelovForecastService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private data class TabItem(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val tabs = listOf(
    TabItem("live",     "Transport", Icons.Filled.Tram),
    TabItem("velov",    "Vélo'v",    Icons.Filled.PedalBike),
    TabItem("ville",    "Autour de moi", Icons.Filled.NearMe),
    TabItem("about",    "Info",      Icons.Filled.Info),
)

/** Un onglet qui en remplace un autre se dessine en même temps que lui, et ce sont souvent deux cartes : Android y passe d'ordinaire 0,7 s. */
private val TAB_CHANGE = tween<Float>(durationMillis = 200)

/**
 * @param openLine ligne d'une notification touchée : sa page s'ouvre sur la carte Transport, puis [onLineOpened] est appelé.
 * @param onReady appelé dès qu'il y a quelque chose à l'écran.
 */
@Composable
fun AlerteTCLApp(openLine: String?, onLineOpened: () -> Unit, onReady: () -> Unit) {
    val context = LocalContext.current
    val store = remember { FavoritesStore(context) }
    val scope = rememberCoroutineScope()
    // Rien à l'écran tant que l'on ne sait pas si l'accueil a été vu
    val seenRevision = store.introSeenRevision.collectAsState(initial = null).value ?: return
    SideEffect(onReady)
    var isIntroOver by rememberSaveable { mutableStateOf(false) }
    val introSteps = remember(seenRevision, isIntroOver) {
        if (isIntroOver) emptyList() else Intro.steps(seenRevision, asksPosition = !hasLocationPermission(context))
    }
    var isAppReady by rememberSaveable { mutableStateOf(introSteps.isEmpty()) }

    Box {
        // Chargée à la fin de l'accueil, pour être prête quand il la découvre
        if (isAppReady) Box(if (introSteps.isEmpty()) Modifier else Modifier.clearAndSetSemantics {}) {
            Tabs(openLine.takeIf { introSteps.isEmpty() }, onLineOpened, store)
        }
        if (introSteps.isNotEmpty()) IntroOverlay(
            introSteps, onLastStep = { isAppReady = true },
            onFinish = {
                isIntroOver = true
                scope.launch { store.setIntroSeen(Intro.REVISION) }
            }
        )
    }
}

/** Les quatre onglets et leur barre. */
@Composable
private fun Tabs(openLine: String?, onLineOpened: () -> Unit, store: FavoritesStore) {
    val nav = rememberNavController()
    val backStackEntry = nav.currentBackStackEntryAsState().value
    val velovForecastNew = showsVelovForecastBadge(store)
    val currentRoute = backStackEntry?.destination?.route

    val show: (String) -> Unit = { tab ->
        nav.navigate(tab) {
            launchSingleTop = true
            restoreState = true
            popUpTo(nav.graph.startDestinationId) { saveState = true }
        }
    }
    // Une notification touchée ouvre la page de sa ligne sur la carte Transport, quel que soit l'onglet affiché
    LaunchedEffect(openLine) { if (openLine != null) show("live") }
    // En démo, « velov… » ouvre l'onglet Vélo'v, « ville » celui d'« Autour de moi »
    LaunchedEffect(Unit) {
        val demo = com.alertetcl.shared.util.DemoShowcase.current ?: return@LaunchedEffect
        when {
            demo.startsWith("velov") -> show("velov")
            demo == "ville" -> show("ville")
            demo == "info" -> show("about")
        }
    }

    Scaffold(
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                NavigationBar(
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(elevation = 6.dp, shape = RoundedCornerShape(28.dp))
                        .clip(RoundedCornerShape(28.dp)),
                    windowInsets = WindowInsets(0),
                ) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route ||
                                       backStackEntry?.destination?.hierarchy?.any { it.route == tab.route } == true,
                            onClick = { show(tab.route) },
                            icon = {
                                BadgedBox(badge = { if (tab.route == "velov" && velovForecastNew) NewBadge() }) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            },
                            label = { TabLabel(tab.label) }
                        )
                    }
                }
            }
        }
    ) { bars ->
        NavHost(
            navController = nav,
            startDestination = "live",
            modifier = Modifier.fillMaxSize(),
            enterTransition = { fadeIn(TAB_CHANGE) },
            exitTransition = { fadeOut(TAB_CHANGE) }
        ) {
            composable("live")    { LiveMapScreen(openLine, onLineOpened) }
            composable("velov")   { VelovScreen() }
            composable("ville")   { CityScreen() }
            composable("about")   { AboutScreen(tabBar = bars.calculateBottomPadding()) }
        }
    }
}

/**
 * Le nom d'un onglet, dans son quart de barre : les lettres un peu resserrées laissent « Autour de moi » sur une ligne, et le
 * texte grossit au plus de 30 %. Au-delà, « Transport » serait coupé en deux sur un écran étroit.
 */
@Composable
private fun TabLabel(name: String) {
    val density = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(density.density, density.fontScale.coerceAtMost(1.3f))) {
        Text(name, letterSpacing = 0.sp, textAlign = TextAlign.Center)
    }
}

/**
 * La pastille « Nouveau » de la prévision Vélo'v, sur l'onglet Vélo'v : le modèle, qui pèse plusieurs Mo, se charge avec les
 * onglets, ou s'y met à jour, sans être lu ; sa disponibilité est relue à chaque retour au premier plan.
 */
@Composable
private fun showsVelovForecastBadge(store: FavoritesStore): Boolean {
    val scope = rememberCoroutineScope()
    val isOpened by store.velovForecastBadgeOpened.collectAsState(initial = true)
    var isAvailable by remember { mutableStateOf(false) }
    var checkedAtMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) { VelovForecastService.shared.keepUpToDate() }
    LifecycleResumeEffect(Unit) {
        val check = scope.launch {
            val now = System.currentTimeMillis()
            isAvailable = isVelovForecastKept(now)
            checkedAtMs = now
        }
        onPauseOrDispose { check.cancel() }
    }
    return NewBadges.showsVelovForecast(isOpened, isAvailable, checkedAtMs)
}

/** Vrai s'il y a une prévision Vélo'v à montrer à [nowMs] ; faux si le téléphone ne sait pas le dire. */
private suspend fun isVelovForecastKept(nowMs: Long): Boolean = try {
    VelovForecastService.shared.isKept(nowMs)
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    false
}
