package com.alertetcl.android.ui.live

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessible
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tram
import androidx.compose.material.icons.filled.Subway
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.TextButton
import com.alertetcl.android.ui.components.BottomSheet
import com.alertetcl.shared.models.PositionFreshness
import com.alertetcl.shared.util.DemoShowcase
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.models.VehicleType
import com.alertetcl.shared.models.VehicleTexts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.alertetcl.shared.services.BusTrackerService
import com.alertetcl.shared.services.WikimediaService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.alertetcl.android.ui.colorFromHex
import com.alertetcl.android.ui.map.MapCircleFab
import com.alertetcl.android.ui.map.enableLocationComponent
import com.alertetcl.android.ui.map.hasLocationPermission
import com.alertetcl.android.ui.map.mapStyleBuilder
import com.alertetcl.android.ui.map.recenterOnUser
import com.alertetcl.android.ui.map.rememberLocateUser
import com.alertetcl.android.ui.map.rememberManagedMapView
import com.alertetcl.shared.models.BusLine
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.LinePalette
import com.alertetcl.shared.models.MergedStop
import com.alertetcl.shared.models.Passage
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.StopLineFocus
import com.alertetcl.shared.models.StopMergingEngine
import com.alertetcl.shared.models.TransitLine
import com.alertetcl.shared.models.TransportMode
import com.alertetcl.shared.models.TransitStop
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.StopApproach
import com.alertetcl.shared.models.StopPassages
import com.alertetcl.shared.models.StopBoard
import com.alertetcl.shared.models.PassageGroup
import com.alertetcl.shared.design.AppColors
import androidx.compose.runtime.mutableStateMapOf
import com.alertetcl.android.ui.components.LineBadge
import com.alertetcl.android.ui.components.LineNumberText
import com.alertetcl.android.ui.components.VehicleIllustration
import com.alertetcl.android.ui.components.openCard
import com.alertetcl.android.ui.components.rememberReducedMotion
import com.alertetcl.android.ui.vehicle3d.LiveVehicleView
import com.alertetcl.shared.geo.StreetRide
import com.alertetcl.shared.geo.StreetRoutes
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.android.ui.theme.compose
import com.alertetcl.shared.services.BusLineService
import com.alertetcl.shared.services.TransitLineService
import com.alertetcl.shared.services.LineTermini
import com.alertetcl.shared.services.TimetableService
import com.alertetcl.shared.services.TransitStopService
import com.alertetcl.shared.vehicle3d.StageLight
import com.alertetcl.shared.viewmodels.LiveVehiclesViewModel
import com.google.gson.JsonObject
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import com.alertetcl.shared.models.MapFilterTexts
import com.alertetcl.shared.models.LinesHub
import com.alertetcl.shared.models.NetworkCut
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.android.ui.lines.LinesCapsule
import com.alertetcl.android.ui.lines.LinesPage
import com.alertetcl.android.ui.lines.LinesSheet
import com.alertetcl.android.ui.cuts.CutPreviewBanner
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.hypot
import kotlin.time.Duration.Companion.seconds


private const val METRO_SRC       = "metro-src"
private const val TRAM_SRC        = "tram-src"
private const val BUS_C_SRC       = "bus-c-src"
private const val BUS_SRC         = "bus-src"
private const val VEHICLES_SRC    = "vehicles-src"
private const val STOPS_SRC       = "stops-src"
private const val METRO_LAYER     = "metro-layer"
private const val TRAM_LAYER      = "tram-layer"
private const val BUS_C_LAYER     = "bus-c-layer"
private const val BUS_LAYER       = "bus-layer"
private const val VEHICLES_HALO_LAYER = "vehicles-halo-layer"
private const val VEHICLES_LAYER  = "vehicles-layer"
private const val VEHICLES_ARROW_LAYER = "vehicles-arrow-layer"
private const val VEHICLES_DOT_DIRECTION_LAYER = "vehicles-dot-direction-layer"
/** Flèche blanche posée sur le point d'un véhicule en dezoom (même image pour toutes les lignes). */
private const val VEHICLE_DOT_DIRECTION_ICON = "vehicle_dot_direction"
private const val STOPS_LAYER       = "stops-layer"        // CircleLayer mode compact
private const val STOPS_BADGE_LAYER = "stops-badge-layer"  // SymbolLayer mode badges (zoom serré)
// Distance (dp) à laquelle un doigt touche une ligne en pointillés.
private const val CUT_TAP_REACH_DP = 12f

// Le temps, en secondes, entre deux pas des véhicules de l'écran dans les rues, et de celui qu'on suit.
private const val FRAME = 0.033

// Précompilé une seule fois — réutilisé dans les LaunchedEffect (parité iOS : aucune allocation par tick)
private val ICON_KEY_REGEX = Regex("[^A-Za-z0-9]")

/**
 * Ordre des couches, du bas vers le haut : lignes coupées en pointillés, tracés des lignes, arrêts, marques
 * des arrêts touchés par une coupure, véhicules (le même ordre que sur iOS, `MapMarkerOrder`). Chaque couche s'insère sous la première couche supérieure déjà présente, ou tout en
 * haut s'il n'y en a pas encore.
 */
private fun addLayerUnder(style: Style, layer: org.maplibre.android.style.layers.Layer, vararg above: String) {
    val anchor = above.firstOrNull { style.getLayer(it) != null }
    if (anchor != null) style.addLayerBelow(layer, anchor) else style.addLayer(layer)
}

/** Normalise un hex TCL vers #RRGGBB lisible par MapLibre */
private fun toMapColor(hex: String): String {
    val c = hex.trim().removePrefix("#")
    return when (c.length) {
        6 -> "#$c"
        8 -> "#${c.substring(2)}" // drop alpha
        else -> AppColors.routeUnknown
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveMapScreen(
    /** Ligne dont la page s'ouvre dans « Lignes et horaires » (notification d'une alerte). */
    openLine: String? = null
) {
    val androidVm: LiveMapAndroidViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val vm = androidVm.vm
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Alertes pour le bandeau trafic en haut
    val alertsAndroidVm: AlertsAndroidViewModel = androidx.lifecycle.viewmodel.compose.viewModel()
    val alertsVm = alertsAndroidVm.alertsVm

    // Lifecycle: stop polling on background, restart on resume (parité iOS scenePhase)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    vm.startPolling()
                    alertsVm.startPolling()
                }
                Lifecycle.Event.ON_STOP -> {
                    vm.stopPolling()
                    alertsVm.stopPolling()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            // Quitter l'onglet doit arrêter les deux polls (dispose() géré par les ViewModels Android)
            vm.stopPolling()
            alertsVm.stopPolling()
        }
    }
    val vehicles     by vm.vehicles.collectAsState()
    val selectedTypes by vm.selectedTypes.collectAsState()
    val isLoading    by vm.isLoading.collectAsState()
    val vehiclesError by vm.errorMessage.collectAsState()
    val isLive       by vm.isLive.collectAsState()
    val lastUpdateMs by vm.lastUpdateEpochMs.collectAsState()

    val alerts by alertsVm.alerts.collectAsState()
    val alertsError by alertsVm.errorMessage.collectAsState()
    val networkCuts by alertsVm.networkCuts.collectAsState()
    // Instant de lecture des coupures (secondes), avancé chaque minute : une ligne coupée ce soir passe
    // en pointillés à l'heure dite sans attendre une nouvelle lecture.
    var cutsNow by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(60_000); cutsNow = System.currentTimeMillis() / 1000 } }
    // Coupure annoncée montrée sur la carte « comme elle sera », jusqu'à « Revenir au direct ».
    var cutPreview by remember { mutableStateOf<NetworkCut?>(null) }
    // Feuille « Lignes et horaires » ouverte, et sur quelle page : la capsule, une ligne coupée touchée
    // sur la carte (sa page) ou une notification.
    var linesRoot by remember { mutableStateOf<LinesPage?>(null) }
    LaunchedEffect(openLine) { openLine?.let { linesRoot = LinesPage.Line(it) } }
    // Échelle et partie visible de la carte.
    var mapCamera by remember { mutableStateOf<MapCamera?>(null) }
    // Sonne à chaque image où la carte bouge, et quand on choisit un véhicule à suivre.
    val mapWakes = remember { Channel<Unit>(Channel.CONFLATED) }
    // Coupures dessinées maintenant, par ligne en majuscules : leurs lignes passent en pointillés. Recalculées
    // chaque minute, elles ne redessinent les tracés que si elles changent.
    val routeCuts = remember(networkCuts, cutsNow, cutPreview) {
        val preview = cutPreview
        val cuts = if (preview != null) listOfNotNull(NetworkCuts.previewCut(preview, cutsNow)) else NetworkCuts.mapCuts(networkCuts, cutsNow)
        cuts.groupBy { it.line.uppercase() }
    }

    val store = remember { com.alertetcl.android.data.FavoritesStore(context) }
    val favorites by store.favoriteLines.collectAsState(initial = emptySet())
    val scope = rememberCoroutineScope()
    val selectedLines by store.selectedLiveLines.collectAsState(initial = emptySet())
    val availableLines = remember(vehicles) {
        vehicles
            .distinctBy { it.lineName }
            .sortedWith(compareBy({ it.vehicleType.sortOrder }, { it.lineName.toIntOrNull() ?: Int.MAX_VALUE }, { it.lineName }))
            .map { it.lineName }
    }
    val showBusTraces   by store.showBusTraces.collectAsState(initial = false)
    val showTramTraces  by store.showTramTraces.collectAsState(initial = true)
    val showMetroTraces by store.showMetroTraces.collectAsState(initial = true)
    val isDark = isSystemInDarkTheme()
    var isSatellite    by remember { mutableStateOf(false) }

    val transitLines = produceState<List<TransitLine>>(initialValue = emptyList()) {
        value = runCatching { TransitLineService.shared.fetchTransitLines() }.getOrDefault(emptyList())
    }
    val busLines = produceState<List<BusLine>>(initialValue = emptyList()) {
        value = runCatching { BusLineService.shared.fetchBusLines() }.getOrDefault(emptyList())
    }
    // Chargé une seule fois au démarrage (comme iOS), affichage contrôlé par zoom/toggle
    val stops = produceState<List<TransitStop>>(initialValue = emptyList()) {
        value = runCatching { TransitStopService.shared.fetchStops() }.getOrDefault(emptyList())
    }
    // Index des fiches horaires : rafraîchit la palette officielle des couleurs de lignes.
    // ... et retire des filtres enregistrés les lignes qui n'existent plus (renumérotation du réseau).
    LaunchedEffect(Unit) {
        val index = runCatching { TimetableService.shared.fetchIndex() }.getOrNull() ?: return@LaunchedEffect
        val saved = store.selectedLiveLines.first()
        val kept = MapFilterTexts.keepKnownLines(saved, index)
        if (kept != saved) store.setSelectedLiveLines(kept)
    }
    // Chaque changement de palette invalide les images de lignes mises en cache dans le style.
    val paletteVersion by LinePalette.version.collectAsState()

    val stopFocus by vm.stopFocus.collectAsState()
    LaunchedEffect(stopFocus) { mapWakes.trySend(Unit) }
    val filteredVehicles by remember {
        derivedStateOf {
            val focus = stopFocus
            // Aperçu d'une coupure annoncée : la carte ne montre pas maintenant, donc aucun véhicule.
            if (cutPreview != null) emptyList()
            // Le filtre d'arrêt prime sur les autres : on veut voir ces bus, quels que soient les réglages.
            else if (focus != null) vehicles.filter(focus::matches)
            else vehicles.filter { it.vehicleType in selectedTypes && (selectedLines.isEmpty() || it.lineName in selectedLines) }
        }
    }

    // MapLibre state
    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var mapStyle    by remember { mutableStateOf<Style?>(null) }
    // Sérialise les appels GL init (addSource/addLayer) — évite la saturation du GL thread au démarrage
    val glInitMutex        = remember { Mutex() }
    val vehiclesLayerReady = remember { mutableStateOf(false) }
    val followedVehicle    = remember { mutableStateOf<FollowedVehicle?>(null) }

    // Stable mutable refs lisibles depuis les callbacks non-composables (click handler)
    val vehiclesRef    = remember { mutableStateOf<List<Vehicle>>(emptyList()) }
    val mergedStopsRef = remember { mutableStateOf<List<MergedStop>>(emptyList()) }
    vehiclesRef.value  = filteredVehicles
    // StopMergingEngine.merge est mémoïsé — recalculé uniquement si stops.value change
    val mergedStops = remember(stops.value) { StopMergingEngine.merge(stops.value) }
    LaunchedEffect(mergedStops) { mergedStopsRef.value = mergedStops }
    // Arrêts prêts pour la recherche de « Lignes et horaires » : un par lieu, avec toutes ses lignes.
    val searchStops by produceState(emptyList<LinesHub.SearchStop>(), mergedStops) {
        value = withContext(Dispatchers.Default) {
            LinesHub.searchableStops(mergedStops.map { LinesHub.SearchStop(it.id, it.nom, it.commune, it.allLines) })
        }
    }

    val density = LocalDensity.current.density

    // Caches pour la boucle tick 100 ms — zéro allocation Gson par tick
    val vehiclePropsCache = remember { HashMap<String, String>() }
    val vehicleArrowCache = remember { HashMap<String, String>() }
    val vehicleGlyphs = rememberVehicleGlyphs()
    val tickSb            = remember { StringBuilder(8192) }

    // Selection state
    // Fiche véhicule ouverte : suit la version la plus récente du véhicule et garde la dernière
    // connue s'il quitte la carte (parité iOS), la fiche signale alors la position obsolète.
    val selectedVehicle = remember { mutableStateOf<Vehicle?>(null) }

    val selectedStop      = remember { mutableStateOf<MergedStop?>(null) }

    // Bottom sheet flags
    var showFilterSheet by remember { mutableStateOf(false) }
    var showErrorsSheet by remember { mutableStateOf(false) }
    var timetableStart by remember { mutableStateOf<TimetableStart?>(null) }

    // Mode démo : ouvrir automatiquement la fiche du cas demandé (parité iOS).
    if (DemoShowcase.isActive) {
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(6_000)
            DemoShowcase.touchedVehicle(DemoShowcase.current)?.let { v ->
                vm.focusOnStop(StopLineFocus.forVehicle(v))
                if (DemoShowcase.current?.startsWith("fiche") == true) selectedVehicle.value = v
            }
            when (DemoShowcase.current) {
                "arret"                  -> selectedStop.value = DemoShowcase.mergedStop()
                "bus-arret"              -> DemoShowcase.stopLineFocus().let { focus ->
                    vm.focusOnStop(focus)
                    fitCameraOnFocus(mapLibreMap, focus, vehicles)
                }
                "alertes", "horaires" -> linesRoot = LinesPage.Hub
                "alertes-ligne", "alertes-options", "horaires-ligne" -> linesRoot = LinesPage.Line(DemoShowcase.LINE)
                "horaires-arrets" -> {
                    linesRoot = LinesPage.Line(DemoShowcase.LINE)
                    runCatching { TimetableService.shared.fetchIndex() }.getOrNull()?.line(DemoShowcase.LINE)?.directions?.firstOrNull()?.let {
                        timetableStart = TimetableStart.ForDirection(DemoShowcase.LINE, it)
                    }
                }
                "horaires-arret", "horaires-course" -> {
                    val stop = DemoShowcase.mergedStop()
                    val passage = DemoShowcase.passages(stop.stops[0].id)[0]
                    selectedStop.value = stop
                    timetableStart = TimetableStart.ForStop(passage.ligne, passage.direction, stop.stops.map { it.id }.toSet(), stop.nom)
                }
                "erreur401"              -> showErrorsSheet = true
                "filtres"                -> showFilterSheet = true
                else                     -> Unit
            }
        }
    }


    val locateUser = rememberLocateUser(mapLibreMap)

    // Position autorisée : point bleu, puis ouverture sur l'utilisateur une seule fois (parité iOS, pas en
    // mode démo). Relu au retour de la demande d'autorisation de l'écran d'accueil.
    var centeredOnUser by remember { mutableStateOf(DemoShowcase.isActive) }
    val showUserLocation: () -> Unit = {
        val map = mapLibreMap
        val style = map?.style
        if (map != null && style != null && hasLocationPermission(context)) {
            if (!map.locationComponent.isLocationComponentActivated) enableLocationComponent(context, map, style)
            if (!centeredOnUser) {
                centeredOnUser = true
                recenterOnUser(context, map, unlessMoved = true)
            }
        }
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) showUserLocation()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val mapView = rememberManagedMapView()

    // Filtres actifs (parité iOS hasActiveFilters — les arrêts sont automatiques, pas un filtre)
    val hasActiveFilters = stopFocus != null ||
        selectedTypes.size != VehicleType.entries.size ||
        showBusTraces || !showTramTraces || !showMetroTraces ||
        selectedLines.isNotEmpty()
    // Filtres enregistrés qui ne laissent plus rien (ligne renumérotée, type sans véhicule) : le dire.
    val filtersHideAll = stopFocus == null && vehicles.isNotEmpty() && filteredVehicles.isEmpty() &&
        (selectedTypes.size != VehicleType.entries.size || selectedLines.isNotEmpty())
    val clearFilters: () -> Unit = {
        vm.clearStopFocus()
        VehicleType.entries.filter { it != VehicleType.METRO && it !in vm.selectedTypes.value }.forEach { vm.toggleType(it) }
        scope.launch {
            store.setSelectedLiveLines(emptySet())
            store.setShowBusTraces(false)
            store.setShowTramTraces(true)
            store.setShowMetroTraces(true)
        }
    }

    // ── UI ────────────────────────────────────────────────────────────────
    Box(modifier = Modifier.fillMaxSize()) {

        // Map
        AndroidView(
            factory = { _ ->
                mapView.also { mv ->
                    mv.getMapAsync { map ->
                        mapLibreMap = map
                        map.uiSettings.isLogoEnabled              = false
                        map.uiSettings.isAttributionEnabled       = false
                        map.uiSettings.isCompassEnabled           = false
                        map.uiSettings.isRotateGesturesEnabled    = false
                        map.cameraPosition = if (DemoShowcase.isActive) {
                            // Mode démo : cadrer la scène simulée au zoom des étiquettes d'âge
                            CameraPosition.Builder()
                                .target(LatLng(DemoShowcase.CENTER_LAT, DemoShowcase.CENTER_LON))
                                .zoom(16.2)
                                .build()
                        } else {
                            CameraPosition.Builder()
                                .target(LatLng(45.764043, 4.835659))
                                .zoom(12.5)
                                .build()
                        }
                        map.addOnCameraIdleListener { mapCamera = readMapCamera(map) }
                        map.addOnCameraMoveListener { mapWakes.trySend(Unit) }
                        map.addOnMapClickListener { latLng ->
                            val screen = map.projection.toScreenLocation(latLng)
                            val pt = PointF(screen.x, screen.y)
                            // Le marqueur touché est celui du dessus : un véhicule, puis un arrêt, puis une ligne coupée.
                            // L'image de celui qu'on suit déborde de lui : c'est alors le plus proche du doigt.
                            val touched = map.queryRenderedFeatures(pt, VEHICLES_LAYER, FOLLOWED_LAYER).minByOrNull { vehicle ->
                                val place = vehicle.geometry() as Point
                                val at = map.projection.toScreenLocation(LatLng(place.latitude(), place.longitude()))
                                hypot(at.x - pt.x, at.y - pt.y)
                            }
                            if (touched != null) {
                                val id = touched.getStringProperty("id")
                                // Toucher un véhicule filtre la carte sur sa ligne ; la fiche s'ouvre depuis le bandeau. Celui
                                // qu'on suit déjà réagit.
                                if (id == followedVehicle.value?.withoutMarker) followedVehicle.value?.touch()
                                else vehicles.firstOrNull { it.id == id }?.let { vm.focusOnStop(StopLineFocus.forVehicle(it)) }
                                return@addOnMapClickListener true
                            }
                            val sf = map.queryRenderedFeatures(pt, STOPS_LAYER, STOPS_BADGE_LAYER)
                            if (sf.isNotEmpty()) {
                                val sid = sf[0].getStringProperty("id")
                                selectedStop.value = mergedStopsRef.value.find { it.id == sid }
                                return@addOnMapClickListener true
                            }
                            // Ligne en pointillés (coupée en ce moment), touchée à un doigt près : sa page.
                            val reach = CUT_TAP_REACH_DP * mv.resources.displayMetrics.density
                            map.queryRenderedFeatures(RectF(pt.x - reach, pt.y - reach, pt.x + reach, pt.y + reach), CUT_ROUTES_LAYER)
                                .firstOrNull()?.getStringProperty("line")
                                ?.let { line ->
                                    linesRoot = LinesPage.Line(line)
                                    return@addOnMapClickListener true
                                }
                            false
                        }
                        map.setStyle(mapStyleBuilder(isSatellite = false, isDark = isDark)) { style ->
                            mapStyle = style
                            mapCamera = readMapCamera(map)
                            showUserLocation()
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Switch base style when satellite toggled (re-applies layers via mapStyle observer)
        LaunchedEffect(isSatellite, isDark) {
            val map = mapLibreMap ?: return@LaunchedEffect
            val builder = mapStyleBuilder(isSatellite, isDark)
            vehiclesLayerReady.value = false
            mapStyle = null
            map.setStyle(builder) { style ->
                enableLocationComponent(context, map, style)
                mapStyle = style
            }
        }

        // ── Top: Traffic Banner + filtre « bus de cet arrêt » ─────────────
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
        if (filtersHideAll) FiltersHideAllBanner(onClear = clearFilters)
        // Aperçu d'une coupure annoncée : la carte ne montre pas maintenant, le bandeau le dit.
        cutPreview?.let { preview ->
            CutPreviewBanner(
                cut = preview,
                title = NetworkCuts.previewTitle(preview, cutsNow) ?: NetworkCuts.subject(preview),
                onClose = { cutPreview = null }
            )
        }
        // Fiche d'arrêt ouverte : elle dit tout de cet arrêt, le bandeau du véhicule ne s'y superpose pas.
        stopFocus?.takeIf { selectedStop.value == null && cutPreview == null }?.let { focus ->
            val vehicleId = focus.vehicleId
            if (vehicleId != null) {
                val vehicle = vehicles.firstOrNull { it.id == vehicleId }
                VehicleFocusBanner(
                    focus = focus,
                    vehicle = vehicle,
                    onMore = { vehicle?.let { selectedVehicle.value = it } },
                    onClose = { vm.clearStopFocus() }
                )
            } else {
                StopFocusBanner(
                    focus = focus,
                    vehicleCount = vehicles.count(focus::matches),
                    onClear = { vm.clearStopFocus() }
                )
            }
        }
        }

        // ── Bottom-left: état des données, puis « Lignes et horaires » ─────
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                // À droite, la place des boutons de la carte.
                .padding(bottom = 96.dp, start = 16.dp, end = 72.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Messages contextuels : flux vide alors que tout fonctionne, ou données figées.
            var statusNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) {
                while (true) { kotlinx.coroutines.delay(5_000); statusNowMs = System.currentTimeMillis() }
            }
            if (vehiclesError == null && !isLoading && lastUpdateMs != null && vehicles.isEmpty()) {
                StatusCapsule("TCL ne transmet aucune position en ce moment")
            }
            val frozenSec = lastUpdateMs?.let { (statusNowMs - it) / 1000 } ?: 0
            if (isLive && frozenSec > 60) {
                StatusCapsule("Dernières données reçues il y a ${Vehicle.formattedAge(frozenSec)}")
            }
            if (vehiclesError != null || alertsError != null) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    shadowElevation = 4.dp,
                    modifier = Modifier.clickable { showErrorsSheet = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(Icons.Filled.Warning, null, tint = Tokens.warning, modifier = Modifier.size(14.dp))
                        val n = (if (vehiclesError != null) 1 else 0) + (if (alertsError != null) 1 else 0)
                        Text("$n source${if (n > 1) "s" else ""} en erreur", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    }
                }
            }
            LinesCapsule(alerts = alerts, file = networkCuts, nowEpoch = cutsNow, onClick = { linesRoot = LinesPage.Hub })
        }

        // ── Bottom-right: filtres et position ─────────────────────────────
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(bottom = 96.dp, end = 16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapCircleFab(icon = Icons.Filled.FilterList, contentDesc = "Filtres", active = hasActiveFilters, onClick = { showFilterSheet = true })
            MapCircleFab(
                icon = Icons.Filled.MyLocation, contentDesc = "Ma position",
                onClick = locateUser
            )
        }
    }

    // ── Map update effects ──────────────────────────────────────────────

    // Line traces — z-order bottom → top: bus → Bus C → tram → métro/funi
    // Une ligne coupée en ce moment passe en pointillés là où elle ne roule pas ([routeCuts]), sous les tracés pleins.
    LaunchedEffect(mapStyle, showBusTraces, showTramTraces, showMetroTraces, transitLines.value, busLines.value, selectedLines, paletteVersion, stopFocus, routeCuts) {
        val style = mapStyle ?: return@LaunchedEffect
        // Filtre actif : seul le tracé de la ligne filtrée reste visible, quels que soient les réglages.
        val focusedLine = stopFocus?.line

        // Capture immutable snapshots avant de switcher sur Default — évite les lectures de
        // Compose State depuis un thread non-Main (undefined behavior dans le snapshot system).
        val capturedBus     = busLines.value
        val capturedTransit = transitLines.value
        val capturedFilters = focusedLine?.let { setOf(it) } ?: selectedLines
        val capturedBusTraces   = showBusTraces || focusedLine != null
        val capturedTramTraces  = showTramTraces || focusedLine != null
        val capturedMetroTraces = showMetroTraces || focusedLine != null
        val capturedCuts = routeCuts

        // Sérialisation GeoJSON incluse dans le withContext(Default) — aucun JSON sur Main
        fun addOrUpdate(src: String, layer: String, geojson: String, width: Float) {
            if (style.getSource(src) == null) {
                style.addSource(GeoJsonSource(src, geojson))
                // Liseré clair sous le tracé pour le détacher du fond, puis le tracé à la couleur de la ligne.
                val casing = LineLayer("$layer-casing", src).withProperties(
                    PropertyFactory.lineColor("#FFFFFF"),
                    PropertyFactory.lineWidth(width + MapStyle.routeCasingExtraWidth.toFloat()),
                    PropertyFactory.lineOpacity(MapStyle.routeCasingOpacity.toFloat()),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                )
                val lineLayer = LineLayer(layer, src).withProperties(
                    PropertyFactory.lineColor(Expression.get("color")),
                    PropertyFactory.lineWidth(width),
                    PropertyFactory.lineOpacity(MapStyle.routeOpacity.toFloat()),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
                )
                // Tout en bas : sous les arrêts et les véhicules.
                addLayerUnder(style, casing, STOPS_LAYER, CUT_MARKS_LAYER, VEHICLES_HALO_LAYER)
                addLayerUnder(style, lineLayer, STOPS_LAYER, CUT_MARKS_LAYER, VEHICLES_HALO_LAYER)
            } else {
                style.getSourceAs<GeoJsonSource>(src)?.setGeoJson(geojson)
            }
        }

        // Construction des GeoJSON en string directe — évite d'allouer des milliers d'objets Point MapLibre
        val allGeoJsons = withContext(Dispatchers.Default) {
            val none = RoutesGeoJson(EMPTY_FEATURE_COLLECTION, emptyList())
            fun routes(shown: Boolean, lines: List<Pair<String, List<List<Double>>>>) =
                if (shown) buildRoutesGeoJson(lines, capturedFilters, capturedCuts) else none
            listOf(
                routes(capturedBusTraces, capturedBus.filter { !it.name.startsWith("C") }.map { it.name to it.coordinates }),
                routes(capturedBusTraces, capturedBus.filter { it.name.startsWith("C") }.map { it.name to it.coordinates }),
                routes(capturedTramTraces, capturedTransit.filter { it.familyTransport.contains("tram", ignoreCase = true) }.map { it.name to it.coordinates }),
                routes(capturedMetroTraces, capturedTransit.filter { !it.familyTransport.contains("tram", ignoreCase = true) }.map { it.name to it.coordinates })
            )
        }

        // Le style a pu être remplacé (satellite / thème) pendant le withContext :
        // toucher un Style invalidé lève IllegalStateException.
        if (!style.isFullyLoaded) return@LaunchedEffect
        glInitMutex.withLock {
            addOrUpdate(BUS_SRC,   BUS_LAYER,   allGeoJsons[0].solid, MapStyle.routeWidth(TransportMode.BUS).toFloat())
            addOrUpdate(BUS_C_SRC, BUS_C_LAYER, allGeoJsons[1].solid, MapStyle.routeWidth(TransportMode.BUS_C).toFloat())
            addOrUpdate(TRAM_SRC,  TRAM_LAYER,  allGeoJsons[2].solid, MapStyle.routeWidth(TransportMode.TRAMWAY).toFloat())
            addOrUpdate(METRO_SRC, METRO_LAYER, allGeoJsons[3].solid, MapStyle.routeWidth(TransportMode.METRO).toFloat())
            syncCutRoutes(style, allGeoJsons.flatMap { it.dotted }, below = arrayOf("$BUS_LAYER-casing", STOPS_LAYER, CUT_MARKS_LAYER, VEHICLES_HALO_LAYER))
        }
    }

    // Vehicle markers
    LaunchedEffect(mapStyle, filteredVehicles, paletteVersion) {
        val style = mapStyle ?: return@LaunchedEffect
        val current = filteredVehicles

        // Register circle body + dot + arrow icons (once per unique line)
        if (style.getImage("no_arrow") == null)
            style.addImage("no_arrow", Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
        if (style.getImage(VEHICLE_DOT_DIRECTION_ICON) == null)
            style.addImage(VEHICLE_DOT_DIRECTION_ICON, vehicleDotDirectionBitmap())

        // Collecte les lignes manquantes sur Main (style.getImage doit rester sur Main),
        // puis construit les bitmaps Canvas sur Default pour ne pas bloquer le UI thread.
        val toBuild = current.map { it.lineName to it.vehicleType }.distinct()
            .filter { (line, type) -> style.getImage(vehicleIconKey(line, type)) == null }
        if (toBuild.isNotEmpty()) {
            val newBitmaps = withContext(Dispatchers.Default) {
                toBuild.flatMap { (line, type) ->
                    listOf(
                        vehicleIconKey(line, type) to vehicleMarkerBitmap(line, vehicleGlyphs.getValue(type)),
                        vehicleDotKey(line)        to vehicleDotBitmap(line),
                        vehicleArrowKey(line)      to bearingArrowBitmap(line)
                    )
                }
            }
            if (!style.isFullyLoaded) return@LaunchedEffect
            newBitmaps.forEach { (key, bmp) -> style.addImage(key, bmp) }
        }

        // Rebuild static caches — runs once per 15s poll, never per 100ms tick
        vehiclePropsCache.clear()
        vehicleArrowCache.clear()
        for (v in current) {
            vehiclePropsCache[v.id] = buildVehicleStaticProps(v)
            vehicleArrowCache[v.id] = vehicleArrowKey(v.lineName)
        }

        if (style.getSource(VEHICLES_SRC) == null) {
            glInitMutex.withLock {
                if (!style.isFullyLoaded) return@LaunchedEffect
                if (style.getSource(VEHICLES_SRC) == null) {
                    style.addSource(GeoJsonSource(VEHICLES_SRC, EMPTY_FEATURE_COLLECTION))
                    // Layer 0 : halo à la couleur de la ligne autour du véhicule sélectionné
                    style.addLayer(CircleLayer(VEHICLES_HALO_LAYER, VEHICLES_SRC).withProperties(
                        PropertyFactory.circleRadius(22f),
                        PropertyFactory.circleColor(Expression.get("line_col")),
                        PropertyFactory.circleOpacity(0.22f),
                        PropertyFactory.circleStrokeColor(Expression.get("line_col")),
                        PropertyFactory.circleStrokeWidth(2f),
                        PropertyFactory.circleStrokeOpacity(0.9f)
                    ).withFilter(Expression.eq(Expression.get("sel"), Expression.literal(1))))
                    // Layer 1 : flèche orbitale — sous le corps (z-index inférieur), masquée en dezoom
                    style.addLayer(SymbolLayer(VEHICLES_ARROW_LAYER, VEHICLES_SRC).withProperties(
                        PropertyFactory.iconImage(
                            Expression.step(
                                Expression.zoom(),
                                Expression.literal("no_arrow"),
                                Expression.literal(MapStyle.ZOOM_VEHICLE_BODY), Expression.get("arrow_icon")
                            )
                        ),
                        PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
                        PropertyFactory.iconRotate(Expression.toNumber(Expression.get("bearing"))),
                        PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_VIEWPORT),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.iconSize(1f)
                    ))
                    // Layer 2 : corps — au-dessus de la flèche, point coloré en dezoom (< 13.5)
                    style.addLayer(SymbolLayer(VEHICLES_LAYER, VEHICLES_SRC).withProperties(
                        PropertyFactory.iconImage(
                            Expression.step(
                                Expression.zoom(),
                                Expression.get("dot_icon"),
                                Expression.literal(MapStyle.ZOOM_VEHICLE_BODY), Expression.get("icon")
                            )
                        ),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.iconSize(1f)
                    ))
                    // Layer 3 : sens de marche sur le point en dezoom (< 13.5), seulement si le cap est connu
                    style.addLayer(SymbolLayer(VEHICLES_DOT_DIRECTION_LAYER, VEHICLES_SRC).withProperties(
                        PropertyFactory.iconImage(
                            Expression.step(
                                Expression.zoom(),
                                Expression.switchCase(
                                    Expression.eq(Expression.get("arrow_icon"), Expression.literal("no_arrow")),
                                    Expression.literal("no_arrow"),
                                    Expression.literal(VEHICLE_DOT_DIRECTION_ICON)
                                ),
                                Expression.literal(MapStyle.ZOOM_VEHICLE_BODY), Expression.literal("no_arrow")
                            )
                        ),
                        PropertyFactory.iconRotate(Expression.toNumber(Expression.get("bearing"))),
                        PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_VIEWPORT),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                        PropertyFactory.iconSize(1f)
                    ))
                }
            }
            vehiclesLayerReady.value = true
        }
    }

    // Au niveau des rues, les véhicules de l'écran suivent celles de leur ligne d'une position à la suivante ; celui qu'on suit, toujours.
    val streets = remember(busLines.value, transitLines.value) { ConcurrentHashMap<String, StreetRoutes>() }
    val followedId = stopFocus?.vehicleId
    LaunchedEffect(streets, vehicles, mapCamera, followedId) {
        val visible = mapCamera?.takeIf { it.showsStreets }?.visible
        fun ridesStreets(v: Vehicle) = v.id == followedId || visible != null && v.coordinate in visible
        vm.followStreets { v -> if (ridesStreets(v)) streets[v.lineName] else null }
        val lines = vehicles.filter(::ridesStreets).map { it.lineName }.toSet() - streets.keys
        withContext(Dispatchers.Default) {
            for (line in lines) streets[line] = StreetRoutes(lineTraces(line, transitLines.value, busLines.value))
        }
    }

    // Les véhicules avancent pas à pas (`MapStyle.vehicleStep`) ; dans les rues, seuls ceux de l'écran comptent et ils avancent de
    // plusieurs points par dixième de seconde : la carte les déplace trois fois plus souvent. Celui qu'on suit a sa propre source,
    // relue à chaque image où il bouge, où la carte bouge.
    // Fixes : (1) race condition → attend que VEHICLES_SRC existe ;
    //         (2) StringBuilder + cache statique → zéro Gson dans le hot path ;
    //         (3) setGeoJson(String) → supprime la double sérialisation MapLibre.
    val isStill by rememberUpdatedState(rememberReducedMotion())
    LaunchedEffect(mapStyle) {
        val style = mapStyle ?: return@LaunchedEffect
        val map = mapLibreMap ?: return@LaunchedEffect
        // Attend que l'init GL vehicles soit terminée — suspend proprement, zéro polling.
        snapshotFlow { vehiclesLayerReady.value }.first { it }
        if (!style.isFullyLoaded) return@LaunchedEffect
        val source = style.getSourceAs<GeoJsonSource>(VEHICLES_SRC) ?: return@LaunchedEffect
        val light = if (isDark && !isSatellite) StageLight.NIGHT else StageLight.DAY
        val followed = FollowedVehicle(style, map, light, density, isStill = { isStill }) { mapWakes.trySend(Unit) }
        followedVehicle.value = followed
        try {
            // Rien ne tourne quand l'application n'est plus à l'écran
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                followed.setRunning(true)
                try {
                    var nextStep = 0.0
                    var shown: Pair<String?, String?>? = null
                    // Un changement de style invalide `source` : sortir plutôt que crasher
                    while (style.isFullyLoaded) {
                        val now = System.currentTimeMillis() / 1000.0
                        val focusedId = vm.stopFocus.value?.vehicleId
                        val vehicle = vehiclesRef.value.firstOrNull { it.id == focusedId && it.isShownOnMap((now * 1000).toLong()) }
                        val isChanging = followed.show(vehicle, vehicle?.let { vm.placeOf(it, now) }, now)

                        val camera = readMapCamera(map)
                        val wanted = focusedId to followed.withoutMarker
                        if (now >= nextStep || wanted != shown) {
                            shown = wanted
                            val current = vehiclesRef.value.filter { it.id != followed.withoutMarker && (!camera.showsStreets || it.coordinate in camera.visible) }
                            source.setGeoJson(buildVehicleGeoJson(current, vehiclePropsCache, vehicleArrowCache, vm, now, tickSb))
                            val isMoving = current.any { vm.isMoving(it, now) }
                            nextStep = now + when {
                                isMoving && camera.showsStreets -> FRAME
                                isMoving -> MapStyle.vehicleStep(camera.zoom)
                                // Relire suffit pour les véhicules qui arrivent ou partent
                                camera.showsStreets -> 0.25
                                else -> 1.0
                            }
                        }
                        kotlinx.coroutines.delay(FRAME.seconds)
                        if (!isChanging && vehicle?.let { vm.isMoving(it, now) } != true) withTimeoutOrNull((nextStep - now - FRAME).seconds) { mapWakes.receive() }
                    }
                } finally {
                    followed.setRunning(false)
                }
            }
        } finally {
            followedVehicle.value = null
            followed.close()
        }
    }

    // Stops — chargés une seule fois par (mapStyle, données stops).
    // La visibilité zoom est gérée nativement par withMinZoom sur les layers :
    //   zoom ≥ 14 → cercles compacts (parité iOS latitudeDelta ≈ 0.018)
    //   zoom ≥ 16 → badges de ligne  (parité iOS latitudeDelta ≈ 0.005)
    // Les icônes sont pré-construites en un seul bloc sur Default — le cache GPU
    // ne croît plus après le premier chargement (fini le freeze par accumulation).
    LaunchedEffect(mapStyle, mergedStops, paletteVersion) {
        val style = mapStyle ?: return@LaunchedEffect
        if (mergedStops.isEmpty()) return@LaunchedEffect

        // Étape 1 (Default) : toutes les métadonnées + GeoJSON complet en un seul passage
        val (geojson, allEntries) = withContext(Dispatchers.Default) {
            val entries = mergedStops.map { stop ->
                val lines = stop.allLines.filter { !it.startsWith("JD", ignoreCase = true) }
                val tier  = StopTier.from(lines)
                val pl    = StopTier.primaryLine(lines)
                val fill  = stopFillHex(tier, pl)
                val key   = if (lines.isNotEmpty())
                    "stop${paletteVersion}_${tier.name}_${pl ?: ""}_" + lines.take(4).joinToString("_")
                else "stop${paletteVersion}_dot_${tier.name}_${pl ?: ""}"
                StopEntry(stop.id, stop.coordinate.longitude, stop.coordinate.latitude,
                          fill, tier.compactR, tier.compactSW, key, lines, tier, pl)
            }
            val json = FeatureCollection.fromFeatures(entries.map { e ->
                Feature.fromGeometry(
                    Point.fromLngLat(e.lon, e.lat),
                    JsonObject().apply {
                        addProperty("id",         e.id)
                        addProperty("fill_color", e.fillHex)
                        addProperty("circle_r",   e.circleR)
                        addProperty("stroke_w",   e.strokeW)
                        addProperty("icon",       e.iconKey)
                    }
                )
            }).toJson()
            json to entries
        }

        // Étape 2 (Main) : enregistrement des bitmaps manquants — style.getImage exige Main
        if (!style.isFullyLoaded) return@LaunchedEffect
        val missing = allEntries.distinctBy { it.iconKey }
            .filter { style.getImage(it.iconKey) == null }
        if (missing.isNotEmpty()) {
            val built = withContext(Dispatchers.Default) {
                missing.associate { e ->
                    e.iconKey to if (e.visibleLines.isNotEmpty())
                        stopBadgeBitmap(e.visibleLines, e.tier, e.primaryLine)
                    else stopCompactBitmap(e.tier, e.primaryLine)
                }
            }
            if (!style.isFullyLoaded) return@LaunchedEffect
            built.forEach { (key, bmp) -> style.addImage(key, bmp) }
        }

        // Étape 3 (Main) : source + layers MapLibre
        if (style.getSource(STOPS_SRC) == null) {
            glInitMutex.withLock {
                if (!style.isFullyLoaded) return@LaunchedEffect
                if (style.getSource(STOPS_SRC) == null) {
                    style.addSource(GeoJsonSource(STOPS_SRC, geojson))
                    val circleLayer = CircleLayer(STOPS_LAYER, STOPS_SRC).withProperties(
                            PropertyFactory.circleColor(Expression.get("fill_color")),
                            PropertyFactory.circleStrokeColor("#FFFFFF"),
                            PropertyFactory.circleRadius(Expression.toNumber(Expression.get("circle_r"))),
                            PropertyFactory.circleStrokeWidth(Expression.toNumber(Expression.get("stroke_w")))
                        )
                    circleLayer.setMinZoom(MapStyle.ZOOM_STOPS.toFloat())
                    circleLayer.setMaxZoom(MapStyle.ZOOM_STOP_BADGES.toFloat()) // exclusif : masqué quand badgeLayer prend le relais
                    val badgeLayer = SymbolLayer(STOPS_BADGE_LAYER, STOPS_SRC).withProperties(
                            PropertyFactory.iconImage(Expression.get("icon")),
                            PropertyFactory.iconAllowOverlap(true),
                            PropertyFactory.iconIgnorePlacement(true),
                            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_CENTER)
                        )
                    badgeLayer.setMinZoom(MapStyle.ZOOM_STOP_BADGES.toFloat())
                    // Sous les marques des coupures et les véhicules, au-dessus des tracés.
                    addLayerUnder(style, circleLayer, CUT_MARKS_LAYER, VEHICLES_HALO_LAYER)
                    addLayerUnder(style, badgeLayer, CUT_MARKS_LAYER, VEHICLES_HALO_LAYER)
                }
            }
        } else {
            style.getSourceAs<GeoJsonSource>(STOPS_SRC)?.setGeoJson(geojson)
        }
    }

    // Coupures du réseau : marques des arrêts touchés, relues à chaque lecture, chaque minute et quand les
    // arrêts changent. Aucune pendant l'aperçu d'une coupure annoncée, qui montre un autre moment.
    LaunchedEffect(mapStyle, networkCuts, cutsNow, cutPreview, mergedStops) {
        val style = mapStyle ?: return@LaunchedEffect
        val file = networkCuts
        val preview = cutPreview
        val capturedStops = mergedStops
        val now = cutsNow
        val marks = withContext(Dispatchers.Default) {
            if (preview != null || file == null) emptyList() else capturedStops.mapNotNull { stop ->
                val mark = NetworkCuts.stopMark(NetworkCuts.stopCuts(file, stop.nom, stop.coordinate, stop.allLines, now), stop.allLines)
                if (mark == NetworkCuts.StopMark.NONE) null else MarkedStop(stop.coordinate, mark)
            }
        }
        if (!style.isFullyLoaded) return@LaunchedEffect
        glInitMutex.withLock {
            if (!style.isFullyLoaded) return@LaunchedEffect
            syncStopMarks(style, marks, below = arrayOf(VEHICLES_HALO_LAYER))
        }
    }

    // « Voir sur la carte » d'une coupure annoncée : les feuilles se ferment, la carte cadre le tronçon,
    // sans les véhicules, jusqu'à « Revenir au direct ».
    val showCut: (NetworkCut) -> Unit = { cut ->
        linesRoot = null
        selectedStop.value = null
        cutPreview = cut
        fitCamera(mapLibreMap, cut.traces.flatMap { it.points }.map { LatLng(it.latitude, it.longitude) })
    }

    // ── Bottom sheets ───────────────────────────────────────────────────

    selectedVehicle.value?.let { selected ->
        // La fiche suit les nouvelles positions tant que le véhicule est sur la carte.
        val v = filteredVehicles.find { it.id == selected.id } ?: selected
        LaunchedEffect(v) { selectedVehicle.value = v }
        // La poignée est posée sur la fiche : le véhicule a toute la hauteur pour sauter.
        BottomSheet(onDismiss = { selectedVehicle.value = null }, dragHandle = null) {
            Box {
                VehicleDetailSheet(v)
                BottomSheetDefaults.DragHandle(Modifier.align(Alignment.TopCenter))
            }
        }
    }
    selectedStop.value?.let { stop ->
        BottomSheet(onDismiss = { selectedStop.value = null }) {
            MergedStopDetailSheet(
                stop = stop,
                vehicles = vehicles,
                onFocus = { focus ->
                    selectedStop.value = null
                    vm.focusOnStop(focus)
                    fitCameraOnFocus(mapLibreMap, focus, vehicles)
                },
                onTimetable = { timetableStart = it },
                onLocateVehicle = { vehicle ->
                    selectedStop.value = null
                    vm.focusOnStop(StopLineFocus.forVehicle(vehicle))
                    fitCamera(mapLibreMap, listOf(LatLng(vehicle.latitude, vehicle.longitude), LatLng(stop.latitude, stop.longitude)))
                },
                networkCuts = networkCuts
            )
        }
    }
    linesRoot?.let { root ->
        LinesSheet(
            root = root,
            viewModel = alertsVm,
            stops = searchStops,
            nowEpoch = cutsNow,
            onStop = { key ->
                // L'arrêt trouvé par la recherche : la feuille se ferme, la carte s'en approche et sa fiche s'ouvre.
                mergedStops.firstOrNull { it.id == key }?.let { stop ->
                    linesRoot = null
                    mapLibreMap?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(stop.latitude, stop.longitude), MapStyle.ZOOM_STOP_BADGES))
                    selectedStop.value = stop
                }
            },
            onTimetable = { timetableStart = it },
            onShowCut = showCut,
            onDismiss = { linesRoot = null }
        )
    }
    timetableStart?.let { start ->
        TimetableDialog(start = start, vehicles = vehicles, onDismiss = { timetableStart = null })
    }
    if (showFilterSheet) {
        BottomSheet(onDismiss = { showFilterSheet = false }) {
            FilterSheet(
                stopFocus = stopFocus,
                onClearStopFocus = { vm.clearStopFocus() },
                isSatellite = isSatellite,
                onToggleSatellite = { isSatellite = !isSatellite },
                selectedTypes = selectedTypes,
                onToggleType = { vm.toggleType(it) },
                selectedLines = selectedLines,
                onToggleLine = { line ->
                    scope.launch {
                        store.setSelectedLiveLines(
                            if (line in selectedLines) selectedLines - line else selectedLines + line
                        )
                    }
                },
                availableLines = availableLines,
                favorites = favorites,
                onToggleFavorite = { scope.launch { store.toggleFavoriteLine(it) } },
                showBusTraces = showBusTraces,
                onToggleBusTraces = { scope.launch { store.setShowBusTraces(!showBusTraces) } },
                showTramTraces = showTramTraces,
                onToggleTramTraces = { scope.launch { store.setShowTramTraces(!showTramTraces) } },
                showMetroTraces = showMetroTraces,
                onToggleMetroTraces = { scope.launch { store.setShowMetroTraces(!showMetroTraces) } },
                hasActiveFilters = hasActiveFilters,
                onClearFilters = clearFilters,
                vehicles = vehicles
            )
        }
    }
    if (showErrorsSheet) {
        BottomSheet(onDismiss = { showErrorsSheet = false }) {
            DataSourceErrorsSheet(
                vehiclesError = vehiclesError, alertsError = alertsError,
                onRetryVehicles = { vm.refresh() }, onRetryAlerts = { alertsVm.refresh() },
                onDismiss = { showErrorsSheet = false }
            )
        }
    }
}

// ── Detail sheets ────────────────────────────────────────────────────────

@Composable
private fun VehicleDetailSheet(v: Vehicle) {
    // Couleur officielle de la ligne du véhicule : toute la fiche s'y accorde.
    val accentColor = colorFromHex(LineColors.backgroundHex(v.lineName))
    val accentText = colorFromHex(LineColors.textHex(v.lineName))
    var vehicleModel by remember { mutableStateOf<String?>(null) }
    var vehiclePhotos by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedPhoto by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(v.fleetNumber) {
        vehicleModel = v.fleetNumber?.let { BusTrackerService.shared.fetchVehicleModel(it) }
        vehicleModel?.let { vehiclePhotos = WikimediaService.shared.fetchPhotoUrls(it) }
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ── Header card ──
        val model = VehicleModel.of(v)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 16.dp)
                .openCard(RoundedCornerShape(20.dp), MaterialTheme.colorScheme.surfaceContainerLow, elevation = 3.dp)
        ) {
            LiveVehicleView(model, v.lineName, v.readableDestination, Modifier.padding(bottom = 10.dp))
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Icône colorée 64×64
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = accentColor,
                    shadowElevation = 4.dp,
                    modifier = Modifier.size(64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = vehicleTypeIcon(v.vehicleType),
                                contentDescription = null,
                                tint = accentText,
                                modifier = Modifier.size(20.dp)
                            )
                            LineNumberText(
                                v.lineName,
                                color = accentText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }
                }

                // Textes droite
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = model.displayName.uppercase(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                    v.readableDestination?.let { destination ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(Icons.Filled.ArrowForward, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(12.dp))
                            Text(destination, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                    // Pastille retard : orange seulement pour un écart (le vert est réservé au direct).
                    val delayColor = if (v.isOffSchedule) Tokens.warning else MaterialTheme.colorScheme.onSurfaceVariant
                    Surface(shape = RoundedCornerShape(50), color = delayColor.copy(alpha = 0.12f)) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.AccessTime, null, tint = delayColor, modifier = Modifier.size(11.dp))
                            Text(v.delayText, color = delayColor, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    // Fraîcheur de la position : âge de la dernière transmission TCL,
                    // mis à jour chaque seconde tant que la fiche est ouverte.
                    if (v.recordedAtEpoch != null) {
                        var nowMs by remember { mutableStateOf(System.currentTimeMillis()) }
                        LaunchedEffect(Unit) {
                            while (true) {
                                nowMs = System.currentTimeMillis()
                                kotlinx.coroutines.delay(1_000)
                            }
                        }
                        val age = v.positionAgeSeconds(nowMs) ?: 0L
                        val freshness = v.positionFreshness(nowMs)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(
                                        freshness.color.compose(),
                                        androidx.compose.foundation.shape.CircleShape
                                    )
                            )
                            Text(
                                "Position transmise par TCL il y a ${Vehicle.formattedAge(age)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (freshness == PositionFreshness.STALE) {
                            Text(
                                "TCL n'a rien envoyé de plus récent pour ce véhicule, sa position réelle a probablement changé.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline
                            )
                        }
                    }
                }
            }
        }

        // ── Dernier arrêt atteint : le seul que TCL donne, sans heure (son horaire prévu ne dit pas quand le véhicule y est passé) ──
        v.lastStop?.let { stop ->
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                    Text(
                        text = VehicleTexts.LAST_STOP.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        letterSpacing = 0.5.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(accentColor)
                            )
                        }
                        Text(
                            text = stop.stopName ?: stop.stopRef,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    }
                }
            }
        }

        // ── Véhicule ──
        v.fleetNumber?.let { fleet ->
            val uriHandler = LocalUriHandler.current
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 3.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
                        Text(
                            text = "VÉHICULE",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            letterSpacing = 0.5.sp
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = accentColor.copy(alpha = 0.12f),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                    Icon(vehicleTypeIcon(v.vehicleType), null, tint = accentColor, modifier = Modifier.size(18.dp))
                                }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(fleet, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                vehicleModel?.let { model ->
                                    Text(model, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Source : bus-tracker.fr", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                }
                                Text(
                                    "Numéro de parc",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                        }
                    }
                    if (vehicleModel != null) {
                        vehicleModel?.let { model ->
                            val encodedQuery = java.net.URLEncoder.encode("$model TCL SYTRAL", "UTF-8")
                            if (vehiclePhotos.isEmpty()) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                Text(
                                    text = "Photos de ce véhicule ↗",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { try { uriHandler.openUri("https://www.google.com/search?q=$encodedQuery&tbm=isch") } catch (_: Exception) {} }
                                        .padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                    if (vehiclePhotos.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Spacer(Modifier.height(8.dp))
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(vehiclePhotos) { url ->
                                WikimediaPhoto(
                                    url = url,
                                    modifier = Modifier
                                        .width(180.dp)
                                        .height(112.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { selectedPhoto = url }
                                )
                            }
                        }
                        Text(
                            text = "Source : Wikimedia Commons (CC-BY-SA)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }

        // ── Footer mis à jour ──
        v.recordedAtEpoch?.let { epoch ->
            val timeStr = java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(
                java.time.Instant.ofEpochSecond(epoch).atZone(java.time.ZoneId.systemDefault())
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Public, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(11.dp))
                Spacer(Modifier.width(5.dp))
                Text("Mis à jour à $timeStr", fontSize = 10.sp, color = MaterialTheme.colorScheme.outline)
            }
        }
    }

    // ── Fullscreen photo viewer ──
    selectedPhoto?.let { url ->
        val context = LocalContext.current
        Dialog(
            onDismissRequest = { selectedPhoto = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { selectedPhoto = null },
                contentAlignment = Alignment.Center
            ) {
                WikimediaPhoto(
                    url = url,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "Fermer",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clickable { selectedPhoto = null }
                )
            }
        }
    }
}

/**
 * Charge une image Wikimedia via le client Ktor partagé (même stack réseau que l'API).
 * Coil échoue sur upload.wikimedia.org depuis Android — bypass complet du réseau Coil.
 * iOS utilise URLSession directement via SwiftUI AsyncImage : comportement équivalent.
 */
@Composable
private fun WikimediaPhoto(url: String, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val bitmap by produceState<ImageBitmap?>(null, url) {
        value = withContext(Dispatchers.IO) {
            WikimediaService.shared.fetchImageBytes(url)
                ?.let { bytes ->
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        ?.asImageBitmap()
                }
        }
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        if (bitmap == null) {
            Box(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) }
        } else {
            Image(
                bitmap = bitmap!!,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

// ── Bottom-sheet helpers ─────────────────────────────────────────────────


@Composable
private fun MergedStopDetailSheet(
    stop: MergedStop,
    /** Positions des véhicules, pour « où est mon bus ». */
    vehicles: List<Vehicle>,
    /** Montre sur la carte les véhicules d'une ligne dans un sens (le parent applique le filtre et referme la fiche). */
    onFocus: (StopLineFocus) -> Unit,
    /** Ouvre la fiche horaire théorique d'une ligne à cet arrêt. */
    onTimetable: (TimetableStart.ForStop) -> Unit,
    /** Cadre la carte sur un véhicule en approche et l'arrêt. */
    onLocateVehicle: (Vehicle) -> Unit,
    /** Coupures du réseau : les horaires prévus pendant une coupure sont retirés et la carte du sens le dit. */
    networkCuts: NetworkCutsFile?
) {
    val context = LocalContext.current
    // Terminus par ligne et sens, pour déduire le sens d'une destination affichée.
    val termini by produceState(initialValue = emptyMap<String, String>()) { value = runCatching { LineTermini.all() }.getOrDefault(emptyMap()) }
    // Ordre des arrêts de chaque sens affiché, chargé une fois par fiche ouverte (« où est mon bus ») ; clé `PassageGroup.key`.
    val timetables = remember(stop.id) { mutableStateMapOf<String, LineTimetable>() }
    val timetableLookups = remember(stop.id) { mutableSetOf<String>() }
    var passagesKey by remember(stop.id) { mutableStateOf(0) }
    var passagesHadError by remember(stop.id) { mutableStateOf(false) }
    val passages = produceState<List<Passage>?>(initialValue = null, stop.id, passagesKey) {
        passagesHadError = false
        var anyError = false
        // Un quai à la fois dès qu'il répond : l'attente perçue est celle du plus rapide, pas du plus lent.
        val loaded = mutableMapOf<Int, List<Passage>>()
        coroutineScope {
            stop.stops.forEach { member ->
                launch {
                    val list = try {
                        TransitStopService.shared.fetchPassagesForStop(member.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        anyError = true
                        emptyList()
                    }
                    loaded[member.id] = list
                    val merged = loaded.values.flatten().sortedBy { it.heurepassage }
                    if (merged.isNotEmpty() || loaded.size == stop.stops.size) value = merged
                }
            }
        }
        passagesHadError = anyError
        if (value == null) value = emptyList()
    }
    // Rafraîchit les passages toutes les 30 s tant que la fiche est ouverte.
    LaunchedEffect(stop.id) {
        while (true) {
            kotlinx.coroutines.delay(30_000)
            passagesKey++
        }
    }
    // Un groupe par ligne et par sens réel (module partagé) : le sens vient du quai du passage, le
    // terminus du sens ; une rame qui s'arrête avant reste dans son sens. Les sens desservis sans
    // passage annoncé sont présents aussi, vides, pour montrer la fiche horaire.
    val allGroups = remember(passages.value, termini) {
        val list = passages.value ?: return@remember emptyList<PassageGroup>()
        StopPassages.group(list, stop.stops.associate { it.id to it.desserte }, termini)
    }
    LaunchedEffect(allGroups, termini) {
        for (group in allGroups) {
            if (!timetableLookups.add(group.key)) continue
            launch {
                runCatching {
                    TimetableService.shared.findForStop(group.line, group.terminus, stop.stops.map { it.id }.toSet(), stop.nom, termini)
                }.getOrNull()?.let { timetables[group.key] = it }
            }
        }
    }
    val timetableSnapshot: Map<String, LineTimetable> = timetables.toMap()
    val stopIds = remember(stop.id) { stop.stops.map { it.id } }
    // Position de l'arrêt dans la fiche de chaque sens.
    val stopIndexes = remember(timetableSnapshot) {
        timetableSnapshot.mapValues { (_, timetable) -> timetable.stopIndexes(stopIds.toSet(), stop.nom) }
    }
    // Un sens qui ne fait qu'arriver ici (terminus) n'est pas affiché : personne n'y monte.
    val groupedPassages = remember(allGroups, timetableSnapshot) {
        allGroups.filter { group ->
            val timetable = timetableSnapshot[group.key]
            group.passages.isNotEmpty() || timetable == null || !StopBoard.isArrivalOnly(timetable, stopIds, stop.nom)
        }
    }
    val approaches = remember(vehicles, timetableSnapshot) {
        val nowMs = System.currentTimeMillis()
        timetableSnapshot.mapValues { (_, timetable) -> StopApproach.approaching(vehicles, timetable, stopIds, stop.nom, nowMs) }
    }
    // L'état de chaque passage se recalcule chaque seconde : aucun délai ne reste figé entre deux rafraîchissements.
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); nowMs = System.currentTimeMillis() } }
    val stopCuts = remember(networkCuts, nowMs / 60_000) {
        NetworkCuts.stopCuts(networkCuts, stop.nom, stop.coordinate, stop.allLines, nowMs / 1000)
    }
    val boards = remember(groupedPassages, approaches, timetableSnapshot, nowMs, stopCuts) {
        groupedPassages.map { group ->
            StopBoard.board(
                group, approaches[group.key].orEmpty(), timetableSnapshot[group.key], stopIndexes[group.key].orEmpty(), nowMs,
                cutWindows = NetworkCuts.windowsAt(stopCuts, group.line, group.directionCode)
            )
        }
    }

    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        .heightIn(max = 620.dp)
        .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {

        // En-tête d'une ligne : le prochain passage doit rester visible sans défiler.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(stop.nom, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (stop.commune.isNotEmpty()) Text(stop.commune, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    if (stop.pmr) Icon(Icons.Filled.Accessible, "Accessible PMR", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp))
                }
            }
            IconButton(onClick = { passagesKey++ }) {
                Icon(Icons.Filled.Refresh, "Rafraîchir les passages", tint = Tokens.accent, modifier = Modifier.size(20.dp))
            }
        }
        when {
            passages.value == null -> {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                        Text("Chargement des passages…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            passagesHadError && groupedPassages.isEmpty() -> {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Filled.Warning, null,
                            tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp)
                        )
                        Text("Impossible de charger les passages", fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { passagesKey++ }) { Text("Réessayer") }
                    }
                }
            }
            groupedPassages.isEmpty() -> {
                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Filled.AccessTime, null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(36.dp)
                        )
                        Text("Aucune ligne connue", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "Nous ne savons pas encore quelles lignes passent ici. Réessayez dans un instant.",
                            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
            else -> boards.forEach { board ->
                val group = board.group
                LineBoardCard(
                    board = board,
                    nowMs = nowMs,
                    timetableKnown = timetables[group.key] != null,
                    onLocate = { status -> status.approach?.let { a -> vehicles.firstOrNull { it.id == a.vehicle.id }?.let(onLocateVehicle) } },
                    onShowOnMap = {
                        onFocus(
                            StopLineFocus(
                                line = group.line,
                                direction = group.directionCode,
                                destination = group.terminus,
                                stopName = stop.nom,
                                latitude = stop.latitude,
                                longitude = stop.longitude
                            )
                        )
                    },
                    onShowTimetable = {
                        onTimetable(TimetableStart.ForStop(group.line, group.terminus, stopIds.toSet(), stop.nom))
                    },
                    cut = NetworkCuts.noticeFor(stopCuts, group.line, group.directionCode)
                )
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/**
 * Remplace le bandeau trafic quand un véhicule a été touché : son dessin, la ligne et sa destination, puis
 * une phrase (dernier arrêt atteint, ponctualité) ; l'âge de la position ne
 * s'affiche que lorsqu'elle date. « Voir plus » pour la fiche, une croix pour retirer le filtre
 * (parité iOS VehicleFocusCard).
 */
@Composable
private fun VehicleFocusBanner(focus: StopLineFocus, vehicle: Vehicle?, onMore: () -> Unit, onClose: () -> Unit) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1000); nowMs = System.currentTimeMillis() } }
    val lineColor = colorFromHex(LineColors.backgroundHex(focus.line))
    val lineText = colorFromHex(LineColors.textHex(focus.line))
    Row(
        modifier = Modifier
            .openCard(
                RoundedCornerShape(18.dp), MaterialTheme.colorScheme.surfaceContainerHigh, elevation = 4.dp,
                border = BorderStroke(1.dp, lineColor.copy(alpha = 0.35f))
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            focus.vehicleModel?.let { VehicleIllustration(it, VehicleDrawing.Place.BANNER) }
            LineBadge(focus.line, size = 22.dp)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(focus.bannerTitle, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Text("→ ${vehicle?.destination ?: focus.destination}", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (vehicle != null) {
                    Button(
                        onClick = onMore,
                        colors = ButtonDefaults.buttonColors(containerColor = lineColor, contentColor = lineText),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp)
                    ) { Text("Voir plus", fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
                FilledTonalIconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Fermer", modifier = Modifier.size(16.dp))
                }
            }
            if (vehicle != null) {
                VehicleStatusLines(vehicle.lastStopLine, vehicle, nowMs)
            } else {
                Text("Véhicule plus suivi pour l'instant", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Les filtres masquent tous les véhicules : une phrase et « Tout afficher » (parité iOS FiltersHideAllBanner). */
@Composable
private fun FiltersHideAllBanner(onClear: () -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 4.dp,
        border = BorderStroke(1.dp, Tokens.warning.copy(alpha = 0.35f)), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Filled.FilterList, null, tint = Tokens.warning, modifier = Modifier.size(22.dp))
            Text(MapFilterTexts.HIDING_EVERYTHING, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                modifier = Modifier.weight(1f))
            TextButton(onClick = onClear) { Text("Tout afficher", fontSize = 12.sp) }
        }
    }
}

/** Bandeau « bus de cet arrêt » sous le bandeau trafic (parité iOS StopFocusBanner). */
@Composable
private fun StopFocusBanner(focus: StopLineFocus, vehicleCount: Int, onClear: () -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LineBadge(focus.line, size = 28.dp, fontSize = 11.sp)
            Column(modifier = Modifier.weight(1f)) {
                Text(focus.bannerTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(focus.bannerSubtitle(vehicleCount), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onClear) { Text("Tout afficher", fontSize = 12.sp) }
        }
    }
}

/** Cadre l'arrêt et les véhicules concernés par le filtre d'arrêt. */
private fun fitCameraOnFocus(map: MapLibreMap?, focus: StopLineFocus, vehicles: List<Vehicle>) {
    fitCamera(map, vehicles.filter(focus::matches).map { LatLng(it.latitude, it.longitude) } + LatLng(focus.latitude, focus.longitude))
}

/** Cadre la carte sur des points, avec un cadre minimal quand ils sont proches. */
private fun fitCamera(map: MapLibreMap?, points: List<LatLng>) {
    val m = map ?: return
    if (points.isEmpty()) return
    val latSpan = points.maxOf { it.latitude } - points.minOf { it.latitude }
    val lonSpan = points.maxOf { it.longitude } - points.minOf { it.longitude }
    // Cadre minimal quand tout est concentré près de l'arrêt (parité iOS : 0,012°).
    if (latSpan < 0.012 && lonSpan < 0.012) {
        val center = LatLng(
            (points.maxOf { it.latitude } + points.minOf { it.latitude }) / 2,
            (points.maxOf { it.longitude } + points.minOf { it.longitude }) / 2
        )
        m.animateCamera(CameraUpdateFactory.newLatLngZoom(center, 14.5))
        return
    }
    val bounds = LatLngBounds.Builder().apply { points.forEach { include(it) } }.build()
    val paddingPx = (56 * android.content.res.Resources.getSystem().displayMetrics.density).toInt()
    m.animateCamera(CameraUpdateFactory.newLatLngBounds(bounds, paddingPx))
}

// ── Traffic Banner / Live Indicator / Filter Sheet ──────────────────────


/** Capsule d'information sobre en bas à gauche de la carte. */
@Composable
private fun StatusCapsule(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 3.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.Warning, null, tint = Tokens.warning, modifier = Modifier.size(14.dp))
            Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun FilterSheet(
    stopFocus: StopLineFocus?,
    onClearStopFocus: () -> Unit,
    isSatellite: Boolean,
    onToggleSatellite: () -> Unit,
    selectedTypes: Set<VehicleType>,
    onToggleType: (VehicleType) -> Unit,
    selectedLines: Set<String>,
    onToggleLine: (String) -> Unit,
    availableLines: List<String>,
    favorites: Set<String>,
    onToggleFavorite: (String) -> Unit,
    showBusTraces: Boolean,
    onToggleBusTraces: () -> Unit,
    showTramTraces: Boolean,
    onToggleTramTraces: () -> Unit,
    showMetroTraces: Boolean,
    onToggleMetroTraces: () -> Unit,
    hasActiveFilters: Boolean,
    onClearFilters: () -> Unit,
    vehicles: List<Vehicle>
) {
    var searchText by remember { mutableStateOf("") }
    var showAllLines by remember { mutableStateOf(false) }
    val countByType = remember(vehicles) { vehicles.groupingBy { it.vehicleType }.eachCount() }
    val presentTypes = VehicleType.entries.filter { (countByType[it] ?: 0) > 0 }.sortedBy { it.sortOrder }
    val filteredLines = if (searchText.isBlank()) availableLines
                        else availableLines.filter { it.contains(searchText, ignoreCase = true) }
    val favoriteLines = filteredLines.filter { it in favorites }
    val otherLines    = filteredLines.filter { it !in favorites }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Filtres", fontSize = 20.sp, fontWeight = FontWeight.Bold)
            if (hasActiveFilters) {
                TextButton(onClick = { onClearFilters(); searchText = ""; showAllLines = false }) {
                    Text("Tout réafficher", color = Tokens.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            if (stopFocus != null) {
                item {
                    FilterSectionTitle("Bus d'un arrêt")
                    FilterCard {
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { onClearStopFocus() }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            LineBadge(stopFocus.line, size = 30.dp, fontSize = 11.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Vers ${stopFocus.destination}", fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("Seuls ces véhicules sont affichés. Touchez pour tout réafficher.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            item {
                FilterSectionTitle("Carte")
                FilterCard {
                    TraceToggleRow(icon = Icons.Filled.Public, label = "Vue satellite", checked = isSatellite, onToggle = onToggleSatellite)
                    HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
                    TraceToggleRow(icon = Icons.Filled.DirectionsBus, label = "Tracés des bus", checked = showBusTraces, onToggle = onToggleBusTraces)
                    HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
                    TraceToggleRow(icon = Icons.Filled.Tram, label = "Tracés des trams", checked = showTramTraces, onToggle = onToggleTramTraces)
                    HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
                    TraceToggleRow(icon = Icons.Filled.Subway, label = "Tracés du métro et du funiculaire", checked = showMetroTraces, onToggle = onToggleMetroTraces)
                }
            }
            if (presentTypes.isNotEmpty()) {
                item {
                    FilterSectionTitle("Véhicules affichés")
                    FilterCard {
                        presentTypes.forEachIndexed { index, type ->
                            if (index > 0) HorizontalDivider(modifier = Modifier.padding(start = 80.dp))
                            val model = VehicleModel.of(type)
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { onToggleType(type) }
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                VehicleIllustration(model, VehicleDrawing.Place.FILTER)
                                Text(model.displayName, modifier = Modifier.weight(1f), fontSize = 15.sp)
                                Text("${countByType[type] ?: 0}", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                                Switch(checked = type in selectedTypes, onCheckedChange = { onToggleType(type) })
                            }
                        }
                    }
                }
            }
            if (availableLines.isNotEmpty()) {
                item {
                    FilterSectionTitle("Lignes")
                    OutlinedTextField(
                        value = searchText,
                        onValueChange = { searchText = it; showAllLines = false },
                        placeholder = { Text("Rechercher une ligne", fontSize = 14.sp) },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)
                    )
                }
                if (favoriteLines.isNotEmpty()) {
                    item { FilterSectionTitle("Favoris") }
                    item {
                        FilterCard {
                            favoriteLines.forEachIndexed { index, line ->
                                if (index > 0) HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
                                LineFilterRow(line, line in selectedLines, true, { onToggleLine(line) }, { onToggleFavorite(line) })
                            }
                        }
                    }
                }
                if (otherLines.isNotEmpty()) {
                    item { FilterSectionTitle("Toutes les lignes") }
                    val shown = if (!showAllLines && otherLines.size > 10) otherLines.take(10) else otherLines
                    item {
                        FilterCard {
                            shown.forEachIndexed { index, line ->
                                if (index > 0) HorizontalDivider(modifier = Modifier.padding(start = 56.dp))
                                LineFilterRow(line, line in selectedLines, false, { onToggleLine(line) }, { onToggleFavorite(line) })
                            }
                            if (!showAllLines && otherLines.size > 10) {
                                HorizontalDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable { showAllLines = true }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Text("Afficher toutes les lignes (${otherLines.size})", color = Tokens.accent, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterSectionTitle(text: String) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp)
    )
}

@Composable
private fun FilterCard(content: @Composable () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Column { content() }
    }
}

@Composable
private fun TraceToggleRow(icon: ImageVector, label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onToggle() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier.size(30.dp).background(Tokens.accent.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, tint = Tokens.accent, modifier = Modifier.size(16.dp))
        }
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = { onToggle() })
    }
}

@Composable
private fun LineFilterRow(
    line: String,
    isSelected: Boolean,
    isFavorite: Boolean,
    onToggle: () -> Unit,
    onToggleFavorite: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onToggle() }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        LineBadge(line, size = 30.dp)
        Text(line, modifier = Modifier.weight(1f), fontSize = 15.sp)
        IconButton(onClick = onToggleFavorite, modifier = Modifier.size(28.dp)) {
            Icon(
                if (isFavorite) Icons.Filled.Star else Icons.Outlined.Star,
                null,
                tint = if (isFavorite) Tokens.favorite else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
        if (isSelected) {
            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        }
    }
}


// ── Vehicle feature helpers ─────────────────────────────────────────────
// Extraits pour éviter la duplication entre le LaunchedEffect(vehicles)
// et la boucle d'interpolation 100 ms.

// La version de la palette fait partie des clés : un changement de couleurs régénère les images.
private fun vehicleIconKey(line: String, type: VehicleType) = "v${LinePalette.version.value}_${type.iconKey}_${line.replace(ICON_KEY_REGEX, "_")}"
private fun vehicleDotKey(line: String)   = "vd${LinePalette.version.value}_${line.replace(ICON_KEY_REGEX, "_")}"
private fun vehicleArrowKey(line: String) = "va${LinePalette.version.value}_${line.replace(ICON_KEY_REGEX, "_")}"

/** Les tracés de [line], dans l'ordre du fichier. */
private fun lineTraces(line: String, transitLines: List<TransitLine>, busLines: List<BusLine>) =
    transitLines.filter { it.name.equals(line, ignoreCase = true) }.map { it.points } +
        busLines.filter { it.name.equals(line, ignoreCase = true) }.map { it.points }

internal const val EMPTY_FEATURE_COLLECTION = "{\"type\":\"FeatureCollection\",\"features\":[]}"

/** GeoJSON des tracés d'un mode : [solid] pour sa couche, [dotted] les morceaux en pointillés (`syncCutRoutes`). */
private class RoutesGeoJson(val solid: String, val dotted: List<String>)

/**
 * GeoJSON des tracés [routes] (ligne, suite de [lon, lat]) sans allouer d'objets Point, les lignes absentes
 * des [filters] non vides écartées. Les tracés d'une ligne coupée en ce moment ([cuts], par ligne en
 * majuscules) sont découpés par `NetworkCuts.linePieces` : leurs morceaux pleins restent avec les autres
 * tracés, leurs morceaux en pointillés partent à part, avec leur ligne, leur couleur et leur épaisseur.
 */
private fun buildRoutesGeoJson(
    routes: List<Pair<String, List<List<Double>>>>,
    filters: Set<String>,
    cuts: Map<String, List<NetworkCuts.MapCut>>
): RoutesGeoJson {
    val solid = StringBuilder("{\"type\":\"FeatureCollection\",\"features\":[")
    val dotted = mutableListOf<String>()
    var first = true
    fun StringBuilder.lineFeature(count: Int, lon: (Int) -> Double, lat: (Int) -> Double, properties: String) {
        append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"LineString\",\"coordinates\":[")
        for (i in 0 until count) {
            if (i > 0) append(',')
            append('[').append(lon(i)).append(',').append(lat(i)).append(']')
        }
        append("]},\"properties\":{").append(properties).append("}}")
    }
    fun addSolid(count: Int, lon: (Int) -> Double, lat: (Int) -> Double, color: String) {
        if (!first) solid.append(',')
        first = false
        solid.lineFeature(count, lon, lat, "\"color\":\"$color\"")
    }
    val cutRoutes = mutableListOf<Pair<String, List<List<Double>>>>()
    for ((name, coordinates) in routes) {
        if (filters.isNotEmpty() && name !in filters) continue
        val coords = coordinates.filter { it.size >= 2 }
        if (coords.size < 2) continue
        if (cuts.containsKey(name.uppercase())) { cutRoutes += name to coords; continue }
        addSolid(coords.size, { coords[it][0] }, { coords[it][1] }, toMapColor(LineColors.routeStrokeHex(name)))
    }
    // Les tracés d'une ligne coupée se découpent ensemble : là où l'aller et le retour se superposent, un seul
    // garde ses pointillés.
    for ((key, lineRoutes) in cutRoutes.groupBy { it.first.uppercase() }) {
        val name = lineRoutes.first().first
        val color = toMapColor(LineColors.routeStrokeHex(name))
        val properties = "\"line\":\"${name.jsonEscape()}\",\"color\":\"$color\",\"width\":${MapStyle.routeWidth(name)}"
        val points = lineRoutes.map { (_, coords) -> coords.mapNotNull { com.alertetcl.shared.geo.LatLng.fromGeoJSON(it) } }
        for (piece in NetworkCuts.linePieces(points, cuts.getValue(key)).flatten()) {
            val p = piece.points
            if (p.size < 2) continue
            if (piece.cut) dotted += StringBuilder().apply { lineFeature(p.size, { p[it].longitude }, { p[it].latitude }, properties) }.toString()
            else addSolid(p.size, { p[it].longitude }, { p[it].latitude }, color)
        }
    }
    solid.append("]}")
    return RoutesGeoJson(solid.toString(), dotted)
}

/** Échappe les caractères JSON spéciaux dans une string. */
internal fun String.jsonEscape(): String =
    if (none { it == '"' || it == '\\' || it < ' ' }) this
    else replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")

/** Fragment JSON des propriétés statiques d'un véhicule (jamais modifié entre 2 polls 15s). */
private fun buildVehicleStaticProps(v: Vehicle): String = buildString {
    append("\"id\":\"");           append(v.id.jsonEscape());           append('"')
    append(",\"line\":\"");        append(v.lineName.jsonEscape());      append('"')
    append(",\"destination\":\""); append(v.destination.jsonEscape());   append('"')
    append(",\"icon\":\"");        append(vehicleIconKey(v.lineName, v.vehicleType));   append('"')
    append(",\"dot_icon\":\"");    append(vehicleDotKey(v.lineName));    append('"')
}

/**
 * Construit le GeoJSON FeatureCollection des véhicules via un StringBuilder réutilisé [sb].
 * Zéro allocation Gson dans le hot path 100 ms — seules lat/lng/bearing changent par tick.
 */
private fun buildVehicleGeoJson(
    vehicles: List<Vehicle>,
    propsCache: HashMap<String, String>,
    arrowCache: HashMap<String, String>,
    vm: LiveVehiclesViewModel,
    nowSec: Double,
    sb: StringBuilder
): String {
    sb.setLength(0)
    sb.append("{\"type\":\"FeatureCollection\",\"features\":[")
    val nowMs = (nowSec * 1000).toLong()
    var first = true
    for (v in vehicles) {
        // Un véhicule peut franchir le délai d'obsolescence entre deux fetchs : il quitte la carte au tick suivant.
        if (!v.isShownOnMap(nowMs)) continue
        if (!first) sb.append(',')
        first = false
        val (coord, bearing) = vm.placeOf(v, nowSec)
        sb.append("{\"type\":\"Feature\",\"geometry\":{\"type\":\"Point\",\"coordinates\":[")
        sb.append(coord.longitude)
        sb.append(',')
        sb.append(coord.latitude)
        sb.append("]},\"properties\":{")
        sb.append(propsCache[v.id] ?: buildVehicleStaticProps(v))
        sb.append(",\"arrow_icon\":\"")
        sb.append(if (bearing != 0.0) (arrowCache[v.id] ?: "no_arrow") else "no_arrow")
        sb.append("\",\"bearing\":")
        sb.append(bearing.toFloat())
        appendDynamicProps(sb, v, vm.stopFocus.value?.vehicleId)
        sb.append("}")
        sb.append("}")
    }
    sb.append("]}")    
    return sb.toString()
}

/** Où la carte montre [v] à l'instant [now], et vers où il est tourné. */
private fun LiveVehiclesViewModel.placeOf(v: Vehicle, now: Double): StreetRide.Place =
    animatedVehicleFor(v.id)?.placeAt(now) ?: StreetRide.Place(v.coordinate, v.bearing)

private fun LiveVehiclesViewModel.isMoving(v: Vehicle, now: Double): Boolean = animatedVehicleFor(v.id)?.isMoving(now) == true

/** Propriétés dynamiques ajoutées au GeoJSON du hot path : sélection et couleur de ligne. */
private fun appendDynamicProps(sb: StringBuilder, v: Vehicle, focusedId: String?) {
    sb.append(",\"sel\":").append(if (v.id == focusedId) 1 else 0)
    sb.append(",\"line_col\":\"").append(LineColors.backgroundHex(v.lineName)).append('"')
}

// ── Bitmap helpers ───────────────────────────────────────────────────────

internal fun parseAndroidColor(hex: String): Int {
    val s = hex.removePrefix("#")
    return try { AndroidColor.parseColor(if (s.length == 6 || s.length == 8) "#$s" else "#888888") }
    catch (_: Exception) { AndroidColor.GRAY }
}

/** Diamètre du disque d'un véhicule, en dp (MapLibre divise par la densité). */
private const val VEHICLE_DISC_DP = 40
/** Espace entre le disque et l'étiquette du numéro (la flèche de cap orbite jusqu'à 27 dp du centre). */
private const val VEHICLE_LABEL_GAP_DP = 8
internal const val VEHICLE_LABEL_HEIGHT_DP = 14

/**
 * Pictogrammes des types de véhicule (icônes Material, en blanc) rendus une fois en bitmap dans la
 * composition ; les marqueurs, construits hors du fil principal, les teintent ensuite à la couleur
 * de texte de la ligne.
 */
@Composable
private fun rememberVehicleGlyphs(): Map<VehicleType, Bitmap> {
    val density = LocalDensity.current
    val painters = VehicleType.entries.associateWith { rememberVectorPainter(vehicleTypeIcon(it)) }
    return remember(painters, density) {
        painters.mapValues { (_, painter) ->
            val px = with(density) { 20.dp.roundToPx() }.coerceAtLeast(1)
            val image = ImageBitmap(px, px)
            CanvasDrawScope().draw(density, LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(image), Size(px.toFloat(), px.toFloat())) {
                with(painter) { draw(size, colorFilter = ColorFilter.tint(Color.White)) }
            }
            image.asAndroidBitmap()
        }
    }
}

/**
 * Marqueur véhicule : disque à la couleur de la ligne portant le pictogramme de son type, et le
 * numéro de ligne dans une capsule juste en dessous. Le bitmap est symétrique autour du disque pour
 * que son centre reste la position du véhicule. La flèche de cap est sur VEHICLES_ARROW_LAYER.
 */
private fun vehicleMarkerBitmap(line: String, glyph: Bitmap): Bitmap {
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    val bg = parseAndroidColor(LineColors.backgroundHex(line))
    val tx = parseAndroidColor(LineColors.textHex(line))
    val disc = VEHICLE_DISC_DP * density
    val half = disc / 2 + (VEHICLE_LABEL_GAP_DP + VEHICLE_LABEL_HEIGHT_DP) * density
    val width = maxOf(disc, vehicleLabelWidth(line, density)).toInt().coerceAtLeast(1)
    val height = (half * 2).toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val cx = width / 2f; val cy = height / 2f; val radius = disc / 2f - density
    canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg; style = Paint.Style.FILL })
    canvas.drawCircle(cx, cy, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(38, 0, 0, 0); style = Paint.Style.STROKE; strokeWidth = density
    })
    // Pictogramme teinté à la couleur de texte de la ligne.
    canvas.drawBitmap(glyph, cx - glyph.width / 2f, cy - glyph.height / 2f, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = android.graphics.PorterDuffColorFilter(tx, android.graphics.PorterDuff.Mode.SRC_IN)
    })
    drawVehicleLabel(canvas, line, cx, cy + disc / 2 + VEHICLE_LABEL_GAP_DP * density, density)
    return bmp
}

private fun vehicleLabelPaint(line: String, density: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = parseAndroidColor(LineColors.textHex(line)); textSize = 10f * density; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
}

internal fun vehicleLabelWidth(line: String, density: Float): Float = vehicleLabelPaint(line, density).measureText(line) + 10f * density

/** Le numéro de [line] dans une capsule à sa couleur, centrée en [cx] sous [top]. */
internal fun drawVehicleLabel(canvas: Canvas, line: String, cx: Float, top: Float, density: Float) {
    val width = vehicleLabelWidth(line, density)
    val rect = RectF(cx - width / 2, top, cx + width / 2, top + VEHICLE_LABEL_HEIGHT_DP * density)
    canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseAndroidColor(LineColors.backgroundHex(line)) })
    canvas.drawRoundRect(rect, rect.height() / 2, rect.height() / 2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.argb(38, 0, 0, 0); style = Paint.Style.STROKE; strokeWidth = density
    })
    val paint = vehicleLabelPaint(line, density)
    canvas.drawText(line, cx, rect.centerY() - (paint.descent() + paint.ascent()) / 2, paint)
}

/** Triangle directionnel (pointe vers le haut = nord), coloré avec la couleur de ligne. */
private fun bearingArrowBitmap(line: String): Bitmap {
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    val bg = parseAndroidColor(LineColors.backgroundHex(line))
    // Bitmap 14×27dp : flèche triangulaire dans les 10dp supérieurs, 17dp transparents en bas.
    // iconAnchor("bottom") place le bas du bitmap au centre du véhicule.
    // iconRotate(bearing) orbit la flèche autour de ce point → pointe toujours vers l'extérieur.
    // Géométrie : cercle radius effectif=19dp (40dp bitmap − 1dp stroke inset).
    // Base de la flèche à 17dp du centre → légèrement en chevauchement → aucun gap visible.
    val w      = (14 * density).toInt().coerceAtLeast(1)
    val h      = (27 * density).toInt().coerceAtLeast(1)
    val hArrow = (10 * density).toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val path = android.graphics.Path()
    path.moveTo(w / 2f, 0f)
    path.lineTo(w.toFloat(), hArrow.toFloat())
    path.lineTo(0f, hArrow.toFloat())
    path.close()
    Canvas(bmp).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg; style = Paint.Style.FILL })
    return bmp
}

/**
 * Point dezoom — disque plat 14dp, couleur de ligne, sans texte ni bordure.
 * Miroir exact du mode simplifié iOS (14 pt) ; le sens de marche s'y pose en blanc (VEHICLES_DOT_DIRECTION_LAYER).
 */
private fun vehicleDotBitmap(line: String): Bitmap {
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    val bg = parseAndroidColor(LineColors.backgroundHex(line))
    val size = (14 * density).toInt().coerceAtLeast(1)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val cx = size / 2f
    Canvas(bmp).drawCircle(cx, cx, cx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = bg; style = Paint.Style.FILL
    })
    return bmp
}

/**
 * Pointe de flèche blanche 8dp (pointe vers le haut = nord), centrée sur le point dezoom et tournée selon le cap.
 * Miroir de `MarkerImageCache.vehicleDotDirection` sur iOS.
 */
private fun vehicleDotDirectionBitmap(): Bitmap {
    val density = android.content.res.Resources.getSystem().displayMetrics.density
    val size = (8 * density).toInt().coerceAtLeast(1).toFloat()
    val bmp = Bitmap.createBitmap(size.toInt(), size.toInt(), Bitmap.Config.ARGB_8888)
    val path = android.graphics.Path()
    path.moveTo(size / 2f, 0f)
    path.lineTo(size, size)
    path.lineTo(size / 2f, size * 0.7f)
    path.lineTo(0f, size)
    path.close()
    Canvas(bmp).drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = AndroidColor.WHITE; style = Paint.Style.FILL })
    return bmp
}

/** Données de rendu précalculées pour un arrêt — partagées entre les deux étapes du LaunchedEffect. */
private data class StopEntry(
    val id: String, val lon: Double, val lat: Double,
    val fillHex: String, val circleR: Float, val strokeW: Float,
    val iconKey: String, val visibleLines: List<String>,
    val tier: StopTier, val primaryLine: String?
)

/**
 * Hiérarchie visuelle des arrêts — miroir exact de l'enum Swift `StopTier`.
 *   compactR  = rayon du cercle intérieur coloré en mode compact (dp)
 *   compactSW = épaisseur de l'anneau blanc en mode compact (dp)
 *   badgeDp   = diamètre total du dot en mode badges (dp)
 *   badgeSW   = épaisseur de l'anneau blanc en mode badges (dp)
 *   fillHex   = couleur de remplissage intérieure (vide pour METRO → couleur de ligne)
 */
private enum class StopTier(
    val compactR:  Float,
    val compactSW: Float,
    val badgeDp:   Int,
    val badgeSW:   Float,
    val fillHex:   String
) {
    METRO   (6.0f, 3.0f, 20, 3.0f, ""),
    TRAMWAY (5.5f, 2.5f, 17, 2.5f, ""),
    BUS_C   (4.7f, 2.2f, 15, 2.2f, AppColors.stopMarkerBusC),
    BUS     (3.75f, 2.0f, 13, 2.0f, AppColors.stopMarkerBus);

    companion object {
        /** Métro et tramway prennent la couleur officielle de leur ligne principale. */
        val usesLineColor = setOf(METRO, TRAMWAY)

        fun from(lines: List<String>): StopTier = when (TransportMode.classifyStopTier(lines)) {
            TransportMode.METRO   -> METRO
            TransportMode.TRAMWAY -> TRAMWAY
            TransportMode.BUS_C   -> BUS_C
            else                  -> BUS
        }
        fun primaryLine(lines: List<String>): String? = TransportMode.primaryStopLine(lines)
    }
}

/**
 * Disque arrêt tier-aware : anneau blanc extérieur + noyau coloré selon la hiérarchie.
 * Utilisé comme fallback en mode badges (arrêts sans ligne visible).
 */
private fun stopCompactBitmap(tier: StopTier, primaryLine: String?): Bitmap {
    val density   = 3f
    val outerDp   = tier.badgeDp.toFloat()
    val outerPx   = (outerDp * density).toInt().coerceAtLeast(1)
    val strokePx  = tier.badgeSW * density
    val bmp       = Bitmap.createBitmap(outerPx, outerPx, Bitmap.Config.ARGB_8888)
    val canvas    = Canvas(bmp)
    val cx = outerPx / 2f; val cy = outerPx / 2f; val rOuter = outerPx / 2f - density * 0.3f
    // Anneau blanc extérieur
    canvas.drawCircle(cx, cy, rOuter, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE; style = Paint.Style.FILL
    })
    // Noyau coloré
    canvas.drawCircle(cx, cy, rOuter - strokePx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = parseAndroidColor(stopFillHex(tier, primaryLine)); style = Paint.Style.FILL
    })
    return bmp
}

/** Couleur du noyau d'un arrêt : celle de la ligne principale pour le métro et le tramway, sinon celle du tier. */
private fun stopFillHex(tier: StopTier, primaryLine: String?): String =
    if (tier in StopTier.usesLineColor) LineColors.backgroundHex(primaryLine ?: "") else tier.fillHex

/**
 * Dot tier-aware + capsules de ligne colorées (mode zoom serré).
 * Équivalent iOS : MergedStopAnnotationView.setBadges()
 *
 * Layout :  ●  (dot centré horizontalement, taille selon tier)
 *           gap 2pt
 *           [C26][T1]…  badges hauteur 11pt
 * Le centre du dot coincide avec le centre vertical du bitmap → ICON_ANCHOR_CENTER.
 */
private fun stopBadgeBitmap(lines: List<String>, tier: StopTier, primaryLine: String?): Bitmap {
    val density    = 3f
    val dotSizePx  = (tier.badgeDp * density).toInt()
    val strokePx   = tier.badgeSW * density
    val badgeH     = (14 * density).toInt()
    val gapPx      = (3  * density).toInt()
    val hPadPx     = (4  * density).toInt()
    val spacingPx  = (2  * density).toInt()
    val textSizePx = 9.5f * density
    val cornerR    = badgeH / 2f

    val capped     = lines.take(4)
    val textPaint  = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.textSize = textSizePx; typeface = Typeface.DEFAULT_BOLD
    }

    val badgeWidths = capped.map { line ->
        (textPaint.measureText(line) + 2 * hPadPx).toInt()
    }
    val totalBadgeW = badgeWidths.sum() + spacingPx * (capped.size - 1).coerceAtLeast(0)
    val totalW      = maxOf(dotSizePx, totalBadgeW)
    // Top padding = badgeH + gap pour que le centre du dot = centre vertical du bitmap
    // (avec ICON_ANCHOR_CENTER, MapLibre place le centre du bitmap sur la coordonnée)
    val topPad = badgeH + gapPx
    val totalH = topPad + dotSizePx + gapPx + badgeH

    val bmp    = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)

    // ── Dot ──────────────────────────────────────────────────────────────
    val dotX = (totalW - dotSizePx) / 2f
    val cx   = dotX + dotSizePx / 2f
    val cy   = topPad + dotSizePx / 2f
    val rOuter = dotSizePx / 2f - density * 0.3f
    // Anneau blanc extérieur
    canvas.drawCircle(cx, cy, rOuter, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE; style = Paint.Style.FILL
    })
    // Noyau coloré
    canvas.drawCircle(cx, cy, rOuter - strokePx, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = parseAndroidColor(stopFillHex(tier, primaryLine)); style = Paint.Style.FILL
    })

    // ── Badges ────────────────────────────────────────────────────────────
    var x = ((totalW - totalBadgeW) / 2f).toInt()
    val y = (topPad + dotSizePx + gapPx).toFloat()

    for ((i, line) in capped.withIndex()) {
        val bw     = badgeWidths[i].toFloat()
        val bgCol  = parseAndroidColor(LineColors.backgroundHex(line))
        val txCol  = parseAndroidColor(LineColors.textHex(line))
        val border = LineColors.needsBorder(line)
        val rect   = RectF(x.toFloat(), y, x + bw, y + badgeH)

        canvas.drawRoundRect(rect, cornerR, cornerR,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgCol; style = Paint.Style.FILL })

        if (border) {
            canvas.drawRoundRect(rect, cornerR, cornerR,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = AndroidColor.parseColor("#C7C7CC")
                    style = Paint.Style.STROKE; strokeWidth = 1.5f
                })
        }

        val textY = y + badgeH / 2f + textSizePx * 0.35f
        canvas.drawText(line, x + bw / 2f, textY,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = txCol; this.textSize = textSizePx
                textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
            })

        x += (bw + spacingPx).toInt()
    }
    return bmp
}



