package com.alertetcl.android.ui.velov

import android.graphics.PointF
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.alertetcl.android.data.FavoritesStore
import com.alertetcl.android.ui.components.MapTopBar
import com.alertetcl.android.ui.components.glass
import com.alertetcl.android.ui.map.MapCircleFab
import com.alertetcl.android.ui.map.MapDataErrorCard
import com.alertetcl.android.ui.map.enableLocationComponent
import com.alertetcl.android.ui.map.mapStyleBuilder
import com.alertetcl.android.ui.map.recenterOnUser
import com.alertetcl.android.ui.map.rememberLocateUser
import com.alertetcl.android.ui.map.rememberManagedMapView
import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.models.ParkingType
import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovForecast
import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.models.VelovTripSearch
import com.alertetcl.shared.models.VelovTripZone
import com.alertetcl.shared.util.DemoShowcase
import com.alertetcl.shared.viewmodels.ParkingViewModel
import com.alertetcl.shared.viewmodels.VelovStationSelection
import com.alertetcl.shared.viewmodels.VelovTripViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import kotlin.math.roundToInt
import com.alertetcl.shared.geo.LatLng as GeoLatLng

/** Toutes les stations sont relevées d'un coup : la région demandée ne sert qu'au contrat de la vue modèle. */
private val LYON = GeoRegion(center = GeoLatLng(45.7600, 4.8400), latitudeDelta = 0.3, longitudeDelta = 0.3)

/** Le relevé des stations est rafraîchi toutes les minutes, comme le relais le garde. */
private const val REFRESH_MS = 60_000L

/** La position est relue à ce rythme pour les distances écrites et le départ d'un trajet. */
private const val POSITION_MS = 5_000L

/** Ce qui est posé en bas de la carte. */
private enum class VelovBottom { TRIP, STATION, TIME, NONE }

/**
 * Onglet Vélo'v (parité iOS `VelovMapView`) : la carte des stations, « Où allez-vous ? » et les filtres
 * en haut, la barre d'heure de la prévision en bas. Une station touchée ouvre sa fiche compacte, une
 * destination choisie ouvre le trajet : la carte se cadre sur la zone du départ, ou de l'arrivée, avec
 * toutes ses stations et leur état à l'heure où l'on y sera ; la marche en pointillés, un trait droit
 * entre les stations retenues. Le geste retour ferme le trajet ou la fiche ouverte.
 *
 * La barre d'heure montrée, la prévision est vue : la pastille « Nouveau » de l'onglet s'éteint.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VelovScreen() {
    val context = LocalContext.current
    val density = LocalDensity.current
    val store = remember { FavoritesStore(context) }
    val scope = rememberCoroutineScope()
    val vm = remember { ParkingViewModel().apply { setType(ParkingType.VELOV) } }
    val trip = remember { VelovTripViewModel() }
    DisposableEffect(Unit) {
        onDispose {
            vm.dispose()
            trip.dispose()
        }
    }

    val velovFilter by store.velovFilter.collectAsState(initial = VelovFilter.ALL)
    val selectFilter: (VelovFilter) -> Unit = { filter -> scope.launch { store.setVelovFilter(filter) } }
    LaunchedEffect(velovFilter) { vm.setVelovFilter(velovFilter) }
    val stations by vm.velovStations.collectAsState()
    val origin by vm.velovOrigin.collectAsState()
    // Nouveau relevé ou autre filtre : le trajet se recalcule.
    LaunchedEffect(stations, origin, velovFilter) { trip.update(stations, origin, velovFilter) }
    // Lu sans l'échéance : l'écran ne se recompose pas quand la barre d'heure glisse.
    val forecastAvailable by remember(vm) { vm.velovForecastPanel.map { it != null }.distinctUntilChanged() }.collectAsState(initial = false)
    LaunchedEffect(forecastAvailable) { if (forecastAvailable) store.setVelovForecastBadgeOpened() }
    val selection by vm.velovSelection.collectAsState()
    val draft by trip.draft.collectAsState()
    val plan by trip.plan.collectAsState()
    val errorMessage by vm.errorMessage.collectAsState()
    var detailsOpen by remember { mutableStateOf(false) }
    // La zone du trajet que montrent la fiche et la carte ; un trajet cherché de nouveau repart du départ.
    var tripZone by remember { mutableStateOf(VelovTripZone.DEPARTURE) }
    LaunchedEffect(draft.searching) { if (draft.searching) tripZone = VelovTripZone.DEPARTURE }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var mapStyle by remember { mutableStateOf<Style?>(null) }
    val isDark = isSystemInDarkTheme()
    var here by remember { mutableStateOf<GeoLatLng?>(null) }
    val position = here?.let { VelovPlace.position(it) }
    // Bas de la carte occupé par la fiche ou la barre, pour cadrer un trajet dans ce qui reste visible.
    val bottomTop = remember { mutableFloatStateOf(0f) }
    val mapHeight = remember { mutableFloatStateOf(0f) }
    val statusBarHeight = WindowInsets.statusBars.getTop(density)

    // Relevé des stations : au premier affichage, toutes les minutes, et au retour au premier plan.
    LaunchedEffect(Unit) {
        vm.loadInRegion(LYON)
        while (true) {
            delay(REFRESH_MS)
            vm.loadInRegion(LYON, forceRefresh = true)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) vm.loadInRegion(LYON, forceRefresh = true)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Mode démo « velov… » : la carte est centrée sur la scène place Bellecour, puis la fiche d'une station
    // s'ouvre pour « velov-station ».
    val demo = DemoShowcase.current?.takeIf { it.startsWith("velov") }
    if (demo != null) {
        LaunchedEffect(mapLibreMap) {
            mapLibreMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(DemoShowcase.CENTER_LAT, DemoShowcase.CENTER_LON), 16.0))
        }
        LaunchedEffect(Unit) {
            store.setVelovFilter(if (demo == "velov-electriques") VelovFilter.ELECTRIC else VelovFilter.ALL)
            if (demo == "velov-station") {
                delay(6_000)
                vm.selectVelovStation(DemoShowcase.velovStations().first())
            }
        }
    }

    BackHandler(enabled = draft.complete) { trip.close() }
    BackHandler(enabled = !draft.complete && selection != null) { vm.selectVelovStation(null) }
    LaunchedEffect(selection == null) { if (selection == null) detailsOpen = false }

    val locateUser = rememberLocateUser(mapLibreMap)
    val mapView = rememberManagedMapView()

    Box(modifier = Modifier.fillMaxSize().onGloballyPositioned { mapHeight.floatValue = it.size.height.toFloat() }) {
        AndroidView(
            factory = { _ ->
                mapView.also { mv ->
                    mv.getMapAsync { map ->
                        map.uiSettings.isLogoEnabled = false
                        map.uiSettings.isAttributionEnabled = false
                        map.uiSettings.isCompassEnabled = false
                        map.cameraPosition = CameraPosition.Builder().target(LatLng(45.764043, 4.835659)).zoom(13.0).build()
                        map.addOnMapClickListener { latLng ->
                            val screen = map.projection.toScreenLocation(latLng)
                            val point = PointF(screen.x, screen.y)
                            if (trip.draft.value.complete) {
                                // Un trajet montré : seules les stations de la zone montrée se choisissent.
                                val found = trip.plan.value?.trip ?: return@addOnMapClickListener false
                                val hit = map.queryRenderedFeatures(point, TRIP_OPTIONS_LAYER).firstOrNull() ?: return@addOnMapClickListener false
                                val id = hit.getNumberProperty("id")?.toInt()
                                val zone = VelovTripZone.entries.firstOrNull { it.name == hit.getStringProperty("zone") }
                                    ?: return@addOnMapClickListener false
                                found.end(zone).options.firstOrNull { it.station.id == id }?.let { trip.choose(zone, it.station) }
                                return@addOnMapClickListener true
                            }
                            val hit = map.queryRenderedFeatures(point, VELOV_LAYER, VELOV_DOT_LAYER).firstOrNull()
                                ?: return@addOnMapClickListener false
                            val id = hit.getNumberProperty("id")?.toInt()
                            vm.velovStations.value.firstOrNull { it.id == id }?.let { vm.selectVelovStation(it) }
                            true
                        }
                        mapLibreMap = map
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Style de la carte, à chaque changement de thème ; la carte s'ouvre sur la position quand elle est connue.
        LaunchedEffect(mapLibreMap, isDark) {
            val map = mapLibreMap ?: return@LaunchedEffect
            val opening = mapStyle == null
            mapStyle = null
            map.setStyle(mapStyleBuilder(isSatellite = false, isDark = isDark)) { style ->
                mapStyle = style
                enableLocationComponent(context, map, style)
                if (opening && demo == null) recenterOnUser(context, map, unlessMoved = true)
            }
        }
        LaunchedEffect(mapLibreMap) {
            val map = mapLibreMap ?: return@LaunchedEffect
            while (true) {
                here = map.knownPosition()
                delay(POSITION_MS)
            }
        }
        LaunchedEffect(mapStyle, isDark) {
            val style = mapStyle ?: return@LaunchedEffect
            drawVelovStations(style, vm, snapshotFlow { velovFilter }, isDark) { trip.plan.value?.trip == null }
        }
        LaunchedEffect(mapStyle, draft, plan, tripZone, velovFilter, isDark) {
            val style = mapStyle ?: return@LaunchedEffect
            val drawing = draft.to?.let { VelovTripDrawing(draft.from, it, plan?.trip, tripZone, velovFilter) }
            syncVelovTripLayers(style, drawing, isDark)
            showVelovStationLayers(style, plan?.trip == null)
        }
        // La zone montrée (le lieu et toutes ses stations) se cadre dans ce que la fiche laisse visible, une
        // fois la fiche posée ; pas quand une station est choisie, ni à chaque relevé.
        val tripKey = plan?.trip?.let { "$tripZone-${draft.from?.coordinate}-${draft.to?.coordinate}" }
        LaunchedEffect(tripKey) {
            val map = mapLibreMap ?: return@LaunchedEffect
            val found = plan?.trip ?: return@LaunchedEffect
            val place = (if (tripZone == VelovTripZone.DEPARTURE) draft.from else draft.to) ?: return@LaunchedEffect
            delay(250)
            val points = listOf(place.coordinate) + found.end(tripZone).options.map { it.station.coordinate }
            val bounds = runCatching {
                LatLngBounds.Builder().apply { points.forEach { include(LatLng(it.latitude, it.longitude)) } }.build()
            }.getOrNull() ?: return@LaunchedEffect
            with(density) {
                val side = 48.dp.roundToPx()
                val top = statusBarHeight + 32.dp.roundToPx()
                val bottom = (mapHeight.floatValue - bottomTop.floatValue).roundToInt().coerceAtLeast(0) + 24.dp.roundToPx()
                runCatching { map.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, side, top, side, bottom), 600) }
            }
        }

        // En haut, « Où allez-vous ? » et les filtres ; un trajet montré les remplace.
        AnimatedVisibility(
            visible = !draft.complete,
            modifier = Modifier.align(Alignment.TopCenter),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut()
        ) {
            MapTopBar {
                VelovSearchCapsule {
                    vm.selectVelovStation(null)
                    trip.beginSearch(position)
                }
                VelovFilterChips(velovFilter, selectFilter, Modifier.fillMaxWidth())
            }
        }

        // Bas de la carte, au-dessus de la barre d'onglets : le bouton de position, puis la fiche du trajet,
        // la fiche compacte d'une station ou la barre d'heure.
        val bottom = when {
            draft.complete -> VelovBottom.TRIP
            selection != null -> VelovBottom.STATION
            forecastAvailable -> VelovBottom.TIME
            else -> VelovBottom.NONE
        }
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, bottom = 96.dp)
                .onGloballyPositioned { bottomTop.floatValue = it.positionInRoot().y },
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MapCircleFab(icon = Icons.Filled.MyLocation, contentDesc = "Ma position", onClick = locateUser)
            AnimatedContent(
                targetState = bottom,
                transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { it / 2 } + fadeOut()) },
                contentAlignment = Alignment.BottomCenter,
                label = "bas de la carte Vélo'v"
            ) { shown ->
                when (shown) {
                    VelovBottom.TRIP -> VelovTripCard(
                        trip = trip,
                        originEpochMs = origin,
                        forecastAvailable = forecastAvailable,
                        filter = velovFilter,
                        position = position,
                        zone = tripZone,
                        onZone = { tripZone = it }
                    )
                    VelovBottom.STATION -> selection?.let { open ->
                        VelovSelectedStation(vm, open, velovFilter, here, onDetails = { detailsOpen = true }) {
                            vm.selectVelovStation(null)
                            trip.startFrom(open.station)
                        }
                    }
                    VelovBottom.TIME -> VelovMapTimeBar(vm)
                    VelovBottom.NONE -> Box(Modifier.fillMaxWidth())
                }
            }
        }

        errorMessage?.let { err ->
            MapDataErrorCard(
                error = err,
                onRetry = { vm.loadInRegion(LYON, forceRefresh = true) },
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }

    if (draft.searching) VelovTripSearchSheet(trip, position, here)

    if (detailsOpen) {
        selection?.let { open ->
            // Ouverte en entier, sans palier à mi-hauteur : le graphique de la prévision se voit dès
            // l'ouverture. Seule la barre du bas est réservée : la fiche n'atteint jamais la barre d'état.
            ModalBottomSheet(
                onDismissRequest = { detailsOpen = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                contentWindowInsets = { WindowInsets.navigationBars }
            ) {
                VelovStationSheet(
                    selection = open,
                    filter = velovFilter,
                    onFilter = selectFilter,
                    initialStep = vm.velovForecastStep.value,
                    here = here,
                    onOpenNeighbour = vm::openVelovNeighbour,
                    onBack = vm::backToPreviousVelovStation,
                    onClose = { detailsOpen = false }
                )
            }
        }
    }
}

/** « Où allez-vous ? », en capsule de verre, qui ouvre la recherche du trajet. */
@Composable
private fun VelovSearchCapsule(onClick: () -> Unit) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .glass(CircleShape, alpha = 0.86f)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(Icons.Filled.Search, null, tint = secondary)
        Text(VelovTripSearch.TITLE, style = MaterialTheme.typography.bodyLarge, color = secondary, maxLines = 1)
    }
}

/**
 * La fiche compacte de la station ouverte, à l'échéance de la barre d'heure. L'échéance est lue ici :
 * l'écran ne se recompose pas quand elle change.
 */
@Composable
private fun VelovSelectedStation(
    vm: ParkingViewModel,
    selection: VelovStationSelection,
    filter: VelovFilter,
    here: GeoLatLng?,
    onDetails: () -> Unit,
    onStart: () -> Unit
) {
    val step by vm.velovForecastStep.collectAsState()
    VelovStationCompactCard(
        selection = selection,
        filter = filter,
        step = step,
        here = here,
        onClose = { vm.selectVelovStation(null) },
        onDetails = onDetails,
        onStart = onStart
    )
}

/**
 * La barre d'heure de la carte, absente sans prévision à montrer. Panneau et échéance sont lus ici : à
 * chaque cran, seule la barre se recompose.
 */
@Composable
private fun VelovMapTimeBar(vm: ParkingViewModel) {
    val panel by vm.velovForecastPanel.collectAsState()
    val step by vm.velovForecastStep.collectAsState()
    val shown = panel ?: return
    val steps = VelovForecast.STEP_COUNT
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        VelovTimeBar(
            panel = shown,
            position = { step.toFloat() / steps },
            onPosition = { vm.setVelovForecastStep((it * steps).roundToInt()) },
            onReset = { vm.setVelovForecastStep(0) },
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth()
        )
    }
}

/** La dernière position connue du point bleu, null tant qu'il n'est pas allumé (position refusée ou inconnue). */
private fun MapLibreMap.knownPosition(): GeoLatLng? = runCatching {
    locationComponent.takeIf { it.isLocationComponentActivated }?.lastKnownLocation
}.getOrNull()?.let { GeoLatLng(it.latitude, it.longitude) }
