package com.alertetcl.android.ui.map

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.Process
import android.os.SystemClock
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import com.alertetcl.android.ui.components.glass
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.geo.LatLng as GeoLatLng
import com.alertetcl.shared.geo.MapOpening
import com.alertetcl.shared.geo.turn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.CompassEngine
import org.maplibre.android.location.CompassListener
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import kotlin.coroutines.resume
import kotlin.math.abs

// ── Styles de fond de carte ─────────────────────────────────────────────────
// Tuiles OpenFreeMap — 100% gratuit, sans clé API

internal const val STYLE_URL_LIBERTY = "https://tiles.openfreemap.org/styles/liberty"
internal const val STYLE_URL_DARK    = "https://tiles.openfreemap.org/styles/fiord"

/** Satellite via raster ESRI World Imagery (gratuit, sans clé). */
internal const val STYLE_JSON_SATELLITE = """{
  "version": 8,
  "sources": {
    "satellite": {
      "type": "raster",
      "tiles": ["https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"],
      "tileSize": 256,
      "attribution": "Tiles © Esri"
    }
  },
  "layers": [{"id": "satellite", "type": "raster", "source": "satellite"}]
}"""

/** Constructeur de style pour l'état d'affichage courant. */
internal fun mapStyleBuilder(isSatellite: Boolean, isDark: Boolean): Style.Builder = when {
    isSatellite -> Style.Builder().fromJson(STYLE_JSON_SATELLITE)
    isDark      -> Style.Builder().fromUri(STYLE_URL_DARK)
    else        -> Style.Builder().fromUri(STYLE_URL_LIBERTY)
}

// ── Cycle de vie du MapView ─────────────────────────────────────────────────

/**
 * MapView géré par le cycle de vie Compose, avec les contournements matériels obligatoires :
 *
 * - `textureMode(true)` (TextureView) est requis sur Samsung One UI 4.x (Android 12) : le
 *   compositor Samsung crashe avec SurfaceView (« Z-order hole punch ») dans Compose.
 * - Sur émulateur, la densité 420 dpi donne un pixelRatio ~2.6 et fait charger ~7× trop de
 *   tuiles : on force 1.0 pour un rendu fluide (et SurfaceView, plus rapide).
 */
@Composable
internal fun rememberManagedMapView(): MapView {
    val context = LocalContext.current
    val isEmulator = Build.FINGERPRINT.startsWith("generic") ||
                     Build.FINGERPRINT.contains("emulator") ||
                     Build.MODEL.contains("Emulator") ||
                     Build.MODEL.contains("Android SDK")
    val isSamsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
    val pixelRatio = if (isEmulator) 1.0f else context.resources.displayMetrics.density
    val mapView = remember {
        MapView(context, MapLibreMapOptions.createFromAttributes(context)
            .textureMode(!isEmulator && isSamsung)
            .pixelRatio(pixelRatio))
    }
    DisposableEffect(Unit) {
        mapView.onCreate(null)
        onDispose {
            // Un onglet quitté arrête sa carte aussitôt, mais une carte qui n'est prête qu'après se met en marche d'elle-même : son point
            // bleu tournait encore une fois la carte fermée, ce qui fermait l'application
            mapView.onStop()
            mapView.onDestroy()
        }
    }
    // En arrière-plan, la carte ne demande plus ni la position ni la boussole
    LifecycleStartEffect(mapView) {
        mapView.onStart()
        mapView.onResume()
        onStopOrDispose {
            mapView.onPause()
            mapView.onStop()
        }
    }
    return mapView
}

/**
 * Pose [mapView] à l'écran, et donne sa carte à [onReady] une fois prête. Compose retient la vue des derniers écrans quittés : ce cadre,
 * vidé en partant, et non la carte avec tout ce qu'elle avait chargé.
 */
@Composable
internal fun ManagedMapView(mapView: MapView, onReady: (MapLibreMap) -> Unit) {
    AndroidView(
        factory = { context -> FrameLayout(context).apply { addView(mapView) }.also { mapView.getMapAsync(onReady) } },
        modifier = Modifier.fillMaxSize(),
        onRelease = FrameLayout::removeAllViews
    )
}

/**
 * Ce qu'un écran tient de sa carte : elle-même, son style. Il l'oublie en partant : Compose retient aussi les boutons des derniers écrans
 * quittés, et tout ce qu'ils connaissent.
 */
@Composable
internal fun <T : Any> rememberMapPart(): MutableState<T?> {
    val part = remember { mutableStateOf<T?>(null) }
    DisposableEffect(Unit) { onDispose { part.value = null } }
    return part
}

// ── Localisation ────────────────────────────────────────────────────────────

/** Position précise ou approximative : Android 12+ laisse l'utilisateur n'accorder que la seconde. */
internal val LOCATION_PERMISSIONS = arrayOf(
    Manifest.permission.ACCESS_FINE_LOCATION,
    Manifest.permission.ACCESS_COARSE_LOCATION
)

internal fun hasLocationPermission(context: Context): Boolean = LOCATION_PERMISSIONS.any {
    ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
}

/** Allume le point bleu d'une carte déjà ouverte, s'il ne l'est pas. */
internal fun showUserDot(context: Context, map: MapLibreMap) {
    map.style?.takeIf { !map.locationComponent.isLocationComponentActivated }?.let { enableLocationComponent(context, map, it) }
}

/** Active le point bleu de position, sans effet si la permission n'est pas accordée. */
internal fun enableLocationComponent(context: Context, map: MapLibreMap, style: Style) {
    if (!hasLocationPermission(context)) return
    @Suppress("MissingPermission")
    map.locationComponent.run {
        activateLocationComponent(
            LocationComponentActivationOptions.builder(context, style)
                .useDefaultLocationEngine(true)
                .build()
        )
        isLocationComponentEnabled = true
        renderMode = RenderMode.COMPASS
        cameraMode = CameraMode.NONE
        // Chaque pas du point redessine la carte entière
        setMaxAnimationFps(30)
        compassEngine?.takeIf { it !is SteadyCompass }?.let { compassEngine = SteadyCompass(it) }
    }
}

/**
 * La boussole du point bleu, sans ses frémissements. Celle de MapLibre annonce un nouveau cap deux fois par seconde, même d'un dixième de
 * degré, et chacun s'anime pendant une demi-seconde : la carte se redessinait sans arrêt dans la main de quelqu'un qui ne bouge pas.
 */
private class SteadyCompass(private val compass: CompassEngine) : CompassEngine by compass {
    private val relays = mutableMapOf<CompassListener, CompassListener>()

    override fun addCompassListener(listener: CompassListener) {
        val relay = object : CompassListener by listener {
            private var shown: Double? = null

            override fun onCompassChanged(heading: Float) {
                if (shown?.let { abs(turn(it, heading.toDouble())) < VISIBLE_TURN } == true) return
                shown = heading.toDouble()
                listener.onCompassChanged(heading)
            }
        }
        relays[listener] = relay
        compass.addCompassListener(relay)
    }

    override fun removeCompassListener(listener: CompassListener) {
        relays.remove(listener)?.let(compass::removeCompassListener)
    }

    private companion object {
        /** En degrés : en dessous, personne ne voit le point tourner. */
        const val VISIBLE_TURN = 3.0
    }
}

/** Où était une carte quand on a quitté son onglet : Android la refait à chaque retour. */
@Composable
internal fun rememberMapCamera(): MutableState<CameraPosition?> = rememberSaveable(saver = cameraSaver) { mutableStateOf(null) }

/**
 * Android rend ce qu'un écran avait gardé même après avoir fermé l'application, des heures plus tard : sa carte s'ouvre alors là où l'on
 * est, pas là où on l'avait laissée.
 */
private val cameraSaver = listSaver<MutableState<CameraPosition?>, Any?>(
    save = { listOf(Process.getStartElapsedRealtime(), it.value) },
    restore = { (launch, camera) -> if (launch == Process.getStartElapsedRealtime()) mutableStateOf(camera as? CameraPosition) else null }
)

/** Une carte sans logo, crédit (il est dans l'onglet Info) ni boussole. */
private fun hideMarks(map: MapLibreMap) = map.uiSettings.run {
    isLogoEnabled = false
    isAttributionEnabled = false
    isCompassEnabled = false
}

/** Prépare une carte dont on ne prendra que l'image, autour de [center] : aucun geste, et la position n'est pas demandée. */
internal fun openStill(map: MapLibreMap, center: GeoLatLng) {
    hideMarks(map)
    map.uiSettings.setAllGesturesEnabled(false)
    map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(center.latitude, center.longitude), 14.0))
}

/** Prépare une carte avant son premier dessin, posée où on l'avait laissée ([camera]), sinon là où l'on est, sinon sur la ville. */
internal fun openMap(context: Context, map: MapLibreMap, camera: MutableState<CameraPosition?>, scope: CoroutineScope, cityZoom: Double) {
    hideMarks(map)
    val left = camera.value
    if (left != null) map.cameraPosition = left
    else {
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(MapOpening.CITY.latitude, MapOpening.CITY.longitude), cityZoom))
        openOnUser(context, map, scope)
    }
    map.addOnCameraIdleListener { camera.value = map.cameraPosition }
}

/**
 * Ouvre une carte là où l'on est ([MapOpening]) : d'un coup, à la dernière position connue du téléphone, puis en glissant si l'on est
 * ailleurs. Une carte qui a bougé entre-temps (geste, arrêt ouvert) reste où elle est. Sans effet si la position n'est pas autorisée.
 * [scope] est celui de l'écran : la position demandée pour une carte ne l'est plus une fois qu'on l'a quittée.
 */
internal fun openOnUser(context: Context, map: MapLibreMap, scope: CoroutineScope) {
    val opening = MapOpening()
    fun goesTo(location: Location) = opening.goesTo(location.place, location.ageSeconds)
    lastUserLocation(context)?.takeIf(::goesTo)?.let { map.moveCamera(cameraOn(it)) }
    if (opening.isSettled) return
    val opened = map.cameraPosition
    scope.launch {
        val fresh = freshUserLocation(context)
        if (fresh != null && map.cameraPosition == opened && goesTo(fresh)) map.animateCamera(cameraOn(fresh))
    }
}

/**
 * Amène la carte sur l'utilisateur : à la dernière position connue si elle est récente, sinon à celle du moment, si le téléphone la donne.
 * Le point bleu s'allume si la position vient d'être autorisée.
 */
internal suspend fun centerOnUser(context: Context, map: MapLibreMap) {
    showUserDot(context, map)
    val last = lastUserLocation(context)
    val place = last?.takeIf { it.ageSeconds < MapOpening.RECENT_SECONDS } ?: freshUserLocation(context) ?: last
    place?.let { map.animateCamera(cameraOn(it)) }
}

private fun cameraOn(location: Location) = CameraUpdateFactory.newLatLngZoom(LatLng(location.latitude, location.longitude), 15.0)

/** La position est autorisée, et la localisation du téléphone allumée. */
internal fun isPhoneLocated(context: Context): Boolean = locationManager(context)?.let(LocationManagerCompat::isLocationEnabled) == true

/** Là où le téléphone nous savait en dernier, s'il le sait. */
internal fun lastUserPlace(context: Context): GeoLatLng? = lastUserLocation(context)?.place

private val Location.place get() = GeoLatLng(latitude, longitude)
private val Location.ageSeconds get() = (SystemClock.elapsedRealtimeNanos() - elapsedRealtimeNanos) / 1e9

private fun locationManager(context: Context): LocationManager? =
    if (hasLocationPermission(context)) context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager else null

/** La dernière position que connaît le téléphone, même ancienne : aucune, bien souvent. */
@SuppressLint("MissingPermission")
private fun lastUserLocation(context: Context): Location? {
    val manager = locationManager(context) ?: return null
    return manager.getProviders(true)
        .mapNotNull { runCatching { manager.getLastKnownLocation(it) }.getOrNull() }
        .maxByOrNull { it.elapsedRealtimeNanos }
}

/** La position du moment, ou rien si elle n'est pas autorisée ou que le téléphone ne la trouve pas en trente secondes. */
@SuppressLint("MissingPermission")
private suspend fun freshUserLocation(context: Context): Location? {
    val manager = locationManager(context) ?: return null
    val providers = manager.getProviders(true)
    val provider = listOfNotNull(
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) LocationManager.FUSED_PROVIDER else null,
        LocationManager.NETWORK_PROVIDER,
        LocationManager.GPS_PROVIDER
    ).firstOrNull { it in providers } ?: return null
    return suspendCancellableCoroutine { answer ->
        val request = CancellationSignal()
        answer.invokeOnCancellation { request.cancel() }
        runCatching {
            LocationManagerCompat.getCurrentLocation(manager, provider, request, ContextCompat.getMainExecutor(context)) { answer.resume(it) }
        }.onFailure { answer.resume(null) }
    }
}

// ── Contrôles ───────────────────────────────────────────────────────────────

/**
 * Bouton rond des contrôles carte (recentrage, satellite, filtres…) : deux couleurs seulement,
 * l'accent sur verre au repos, verre plein d'accent avec pictogramme blanc quand il est actif.
 */
@Composable
internal fun MapCircleFab(
    icon: ImageVector,
    contentDesc: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    SmallFloatingActionButton(
        onClick = onClick,
        shape = CircleShape,
        containerColor = if (active) Tokens.accent else MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
        contentColor = if (active) Color.White else Tokens.accent,
        modifier = Modifier.glass(CircleShape, alpha = 0f),
    ) {
        Icon(icon, contentDesc, modifier = Modifier.size(22.dp))
    }
}
