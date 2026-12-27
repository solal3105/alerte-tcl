package com.alertetcl.android.ui.travaux

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Construction
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Plumbing
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.Tram
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.alertetcl.android.ui.components.BottomSheet
import com.alertetcl.shared.models.Travaux
import com.alertetcl.android.ui.components.MapTopBar
import com.alertetcl.android.ui.components.WhileShown
import com.alertetcl.android.ui.map.LocateButton
import com.alertetcl.android.ui.map.MapCircleFab
import com.alertetcl.android.ui.map.MapDataErrorCard
import com.alertetcl.android.ui.map.MapLoadingCard
import com.alertetcl.android.ui.map.enableLocationComponent
import com.alertetcl.android.ui.map.mapStyleBuilder
import com.alertetcl.android.ui.map.openMap
import com.alertetcl.android.ui.map.rememberManagedMapView
import com.alertetcl.android.ui.map.rememberMapCamera
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.models.TravauxImportance
import com.alertetcl.shared.models.TravauxNatureChantier
import com.alertetcl.shared.models.TravauxType
import com.alertetcl.shared.viewmodels.TravauxViewModel
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

private const val AREAS_SRC = "travaux-areas-src"
private const val MARKERS_SRC = "travaux-markers-src"
private const val AREAS_LAYER = "travaux-areas-layer"
private const val OUTLINE_LAYER = "travaux-outline-layer"
private const val MARKERS_LAYER = "travaux-markers-layer"

/** Ce qui fait l'aspect d'un chantier sur la carte : la couleur de son avancement, son type et la gêne qu'il cause. */
private data class TravauxLook(val colorHex: String, val type: TravauxType, val importance: TravauxImportance) {
    val key: String get() = "travaux_${colorHex}_${type}_$importance"
}

/** Garde les types de chantiers choisis quand on passe sur un autre onglet. */
private val natureSaver = listSaver<Set<TravauxNatureChantier>, String>(
    save = { chosen -> chosen.map { it.name } },
    restore = { names -> TravauxNatureChantier.entries.filter { it.name in names }.toSet() }
)

/** Carte des chantiers, ouverte depuis l'accueil de l'onglet « Autour de moi », sous [header] (la capsule de retour). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TravauxScreen(header: @Composable () -> Unit) {
    val vm = remember { TravauxViewModel() }
    val context = LocalContext.current
    DisposableEffect(Unit) { onDispose { vm.dispose() } }
    WhileShown { vm.load() }

    val travaux by vm.travaux.collectAsState()
    val isLoading by vm.isLoading.collectAsState()
    val errorMsg by vm.errorMessage.collectAsState()
    var selected by remember { mutableStateOf<Travaux?>(null) }

    var mapLibreMap by remember { mutableStateOf<MapLibreMap?>(null) }
    var mapStyle by remember { mutableStateOf<Style?>(null) }
    val isDark = isSystemInDarkTheme()
    var isSatellite by rememberSaveable { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }

    // Local filter state (shared VM ne porte pas les filtres)
    var selectedNatureChantiers by rememberSaveable(stateSaver = natureSaver) { mutableStateOf(TravauxNatureChantier.entries.toSet()) }
    var searchText by rememberSaveable { mutableStateOf("") }
    val hasActiveFilters = selectedNatureChantiers.size != TravauxNatureChantier.entries.size || searchText.isNotEmpty()

    val filteredTravaux = remember(travaux, selectedNatureChantiers, searchText) {
        travaux.filter { t ->
            t.natureChantier in selectedNatureChantiers &&
            (searchText.isEmpty() ||
             t.nom.contains(searchText, ignoreCase = true) ||
             t.nomChantier.contains(searchText, ignoreCase = true) ||
             t.commune.contains(searchText, ignoreCase = true) ||
             t.intervenant.contains(searchText, ignoreCase = true))
        }
    }

    val travauxRef = remember { mutableStateOf<List<Travaux>>(emptyList()) }
    travauxRef.value = filteredTravaux

    val scope = rememberCoroutineScope()
    val camera = rememberMapCamera()
    val mapView = rememberManagedMapView()

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { _ ->
                mapView.also { mv ->
                    mv.getMapAsync { map ->
                        mapLibreMap = map
                        openMap(context, map, camera, scope, cityZoom = 12.5)
                        map.addOnMapClickListener { latLng ->
                            val screen = map.projection.toScreenLocation(latLng)
                            val pt = PointF(screen.x, screen.y)
                            val hits = map.queryRenderedFeatures(pt, MARKERS_LAYER)
                            if (hits.isNotEmpty()) {
                                val id = hits[0].getStringProperty("id")
                                selected = travauxRef.value.find { it.id == id }
                                true
                            } else false
                        }
                        map.setStyle(mapStyleBuilder(isSatellite, isDark)) { style ->
                            mapStyle = style
                            enableLocationComponent(context, map, style)
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        // Switch base style on satellite toggle
        LaunchedEffect(isSatellite, isDark) {
            val map = mapLibreMap ?: return@LaunchedEffect
            val builder = mapStyleBuilder(isSatellite, isDark)
            mapStyle = null
            map.setStyle(builder) { style ->
                mapStyle = style
                enableLocationComponent(context, map, style)
            }
        }

        MapTopBar(modifier = Modifier.align(Alignment.TopCenter)) { header() }

        if (isLoading && travaux.isEmpty() && errorMsg == null) MapLoadingCard("Chargement des chantiers…", Modifier.align(Alignment.Center))
        errorMsg?.takeIf { travaux.isEmpty() }?.let { error ->
            MapDataErrorCard(error, onRetry = vm::retry, modifier = Modifier.align(Alignment.Center))
        }

        // Bottom-right FABs (3) — parité iOS
        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(bottom = 96.dp, end = 16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MapCircleFab(icon = Icons.Filled.Public, contentDesc = "Vue satellite", active = isSatellite, onClick = { isSatellite = !isSatellite })
            MapCircleFab(icon = Icons.Filled.FilterList, contentDesc = "Filtres", active = hasActiveFilters, onClick = { showFilterSheet = true })
            LocateButton(mapLibreMap)
        }
    }

    // L'emprise et le repère de chaque chantier, préparés hors du fil de l'interface. Une image par aspect : des centaines de chantiers
    // en partagent quelques dizaines.
    LaunchedEffect(mapStyle, filteredTravaux) {
        val style = mapStyle ?: return@LaunchedEffect
        val now = System.currentTimeMillis() / 1000
        val looks = filteredTravaux.map { TravauxLook(AppColors.travauxProgress(it.completionPercentage(now)), it.type, it.importance) }
        val missing = looks.distinct().filter { style.getImage(it.key) == null }
        val (areas, markers, images) = withContext(Dispatchers.Default) {
            val shown = filteredTravaux.zip(looks)
            Triple(
                FeatureCollection.fromFeatures(shown.flatMap { (travaux, look) -> areaFeatures(travaux, look) }),
                FeatureCollection.fromFeatures(shown.map { (travaux, look) -> markerFeature(travaux, look) }),
                missing.associate { it.key to travauxMarkerBitmap(it) }
            )
        }
        // Le style a pu être remplacé (thème, satellite) pendant la préparation
        if (!style.isFullyLoaded) return@LaunchedEffect
        images.forEach { (key, bitmap) -> style.addImage(key, bitmap) }
        val source = style.getSourceAs<GeoJsonSource>(AREAS_SRC)
        if (source != null) {
            source.setGeoJson(areas)
            style.getSourceAs<GeoJsonSource>(MARKERS_SRC)?.setGeoJson(markers)
            return@LaunchedEffect
        }
        style.addSource(GeoJsonSource(AREAS_SRC, areas))
        val fill = FillLayer(AREAS_LAYER, AREAS_SRC).withProperties(PropertyFactory.fillColor(Expression.get("color")), PropertyFactory.fillOpacity(0.35f))
        val outline = LineLayer(OUTLINE_LAYER, AREAS_SRC).withProperties(
            PropertyFactory.lineColor(Expression.get("color")),
            PropertyFactory.lineWidth(3f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
        )
        for (layer in listOf(fill, outline)) {
            layer.setMinZoom(MapStyle.ZOOM_WORK_AREAS.toFloat())
            style.addLayer(layer)
        }
        style.addSource(GeoJsonSource(MARKERS_SRC, markers))
        style.addLayer(SymbolLayer(MARKERS_LAYER, MARKERS_SRC).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconSize(1f)
        ))
    }

    if (showFilterSheet) {
        BottomSheet(onDismiss = { showFilterSheet = false }) {
            TravauxFiltersSheet(
                searchText = searchText,
                onSearchChange = { searchText = it },
                selectedNatureChantiers = selectedNatureChantiers,
                onToggleNature = { n ->
                    val s = selectedNatureChantiers.toMutableSet()
                    if (n in s) { if (s.size > 1) s.remove(n) } else s.add(n)
                    selectedNatureChantiers = s
                },
                filteredCount = filteredTravaux.size,
                onReset = {
                    selectedNatureChantiers = TravauxNatureChantier.entries.toSet()
                    searchText = ""
                },
                onDismiss = { showFilterSheet = false }
            )
        }
    }

    selected?.let { t ->
        BottomSheet(onDismiss = { selected = null }) { TravauxDetailSheet(t) }
    }
}

@Composable
private fun TravauxFiltersSheet(
    searchText: String,
    onSearchChange: (String) -> Unit,
    selectedNatureChantiers: Set<TravauxNatureChantier>,
    onToggleNature: (TravauxNatureChantier) -> Unit,
    filteredCount: Int,
    onReset: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 12.dp)) {
            Text("Filtres", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onDismiss) { Text("Terminé", fontWeight = FontWeight.SemiBold) }
        }

        OutlinedTextField(
            value = searchText,
            onValueChange = onSearchChange,
            placeholder = { Text("Rechercher...", color = MaterialTheme.colorScheme.onSurfaceVariant) },
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            shape = MaterialTheme.shapes.medium,
            singleLine = true
        )

        HorizontalDivider()
        Text(
            "Type de chantier",
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 10.dp)
        )

        TravauxNatureChantier.entries.forEach { nature ->
            val color = Color(AndroidColor.parseColor(nature.colorHex))
            val selected = nature in selectedNatureChantiers
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleNature(nature) }
                    .padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(shape = CircleShape, color = color.copy(alpha = 0.15f), modifier = Modifier.size(34.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(natureChantierIcon(nature), contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                    }
                }
                Text(nature.displayName, modifier = Modifier.weight(1f), fontSize = 15.sp)
                Icon(
                    if (selected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            HorizontalDivider()
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Chantiers affichés", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("$filteredCount", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        }

        HorizontalDivider()
        TextButton(onClick = onReset, modifier = Modifier.fillMaxWidth()) {
            Text("Réinitialiser les filtres", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(8.dp))
    }
}

private fun natureChantierIcon(nc: TravauxNatureChantier): ImageVector = when (nc) {
    TravauxNatureChantier.TRANSPORTS_COMMUN -> Icons.Filled.Tram
    TravauxNatureChantier.CYCLAB            -> Icons.Filled.DirectionsBike
    TravauxNatureChantier.ESPACE_PUBLIC     -> Icons.Filled.Business
    TravauxNatureChantier.CARREFOUR         -> Icons.Filled.Traffic
    TravauxNatureChantier.ASSAINISSEMENT    -> Icons.Filled.WaterDrop
    TravauxNatureChantier.AUTRE             -> Icons.Filled.Construction
}


@Composable
private fun TravauxDetailSheet(t: Travaux) {
    val now = System.currentTimeMillis() / 1000L
    val pct = t.completionPercentage(now)
    val pColor = Color(AndroidColor.parseColor(AppColors.travauxProgress(pct)))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Progress circle (iOS parity)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        ) {
            CircularProgressIndicator(
                progress = { 1f },
                modifier = Modifier.size(130.dp),
                color = pColor.copy(alpha = 0.2f),
                strokeWidth = 10.dp,
                trackColor = Color.Transparent
            )
            CircularProgressIndicator(
                progress = { (pct / 100.0).toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.size(130.dp),
                color = pColor,
                strokeWidth = 10.dp,
                trackColor = Color.Transparent
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    "${pct.toInt()}%",
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                    color = pColor
                )
                Text("Réalisé", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Avancement badge
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Surface(color = pColor, shape = RoundedCornerShape(50)) {
                Text(
                    t.avancement.displayName,
                    color = if (pColor.luminance() > 0.179f) Tokens.onLight else Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }

        // Type card
        Surface(color = pColor.copy(alpha = 0.08f), shape = MaterialTheme.shapes.large) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(color = pColor.copy(alpha = 0.18f), shape = CircleShape, modifier = Modifier.size(44.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = typeImageVector(t.type.iconKey),
                            contentDescription = t.type.displayName,
                            tint = pColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column {
                    Text(t.type.displayName, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                    Text(t.natureChantier.displayName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Nom + commune
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.large) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(t.nomChantier.ifEmpty { t.nom }, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyLarge)
                Text(t.commune, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (t.intervenant.isNotEmpty()) {
                    Text(t.intervenant, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                t.precisionLocalisation?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        ImportanceBadge(t.importance)

        // Perturbation
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Perturbation", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(t.typePerturbation.raw, fontSize = 13.sp)
            }
        }

        // Description
        t.description?.let {
            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.medium) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Description", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(it, fontSize = 13.sp)
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ImportanceBadge(imp: TravauxImportance) {
    val label = imp.displayName
    val c = Tokens.travauxImportance(imp)
    Surface(color = c.copy(alpha = 0.18f), shape = MaterialTheme.shapes.small) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = c
        )
    }
}

/** Couleur de progression identique à iOS : 0% rouge → 100% vert, par paliers de 10%. */
/** Icône vectorielle Material correspondant au type de travaux (pour Compose). */
private fun typeImageVector(iconKey: String): ImageVector = when (iconKey) {
    "tram"        -> Icons.Filled.Tram
    "metro"       -> Icons.Filled.Train
    "road"        -> Icons.Filled.Traffic
    "drop"        -> Icons.Filled.WaterDrop
    "flame"       -> Icons.Filled.Whatshot
    "bolt"        -> Icons.Filled.Bolt
    "pipe"        -> Icons.Filled.Plumbing
    "antenna"     -> Icons.Filled.Sensors
    "thermometer" -> Icons.Filled.Thermostat
    "bike"        -> Icons.Filled.DirectionsBike
    else          -> Icons.Filled.Construction
}

/**
 * Convertit une liste de PathNode Compose en android.graphics.Path, mis à l'échelle [scale].
 * Supporte tous les types de noeuds SVG utilisés dans les icônes Material.
 */
private fun pathNodesToAndroidPath(pathData: List<PathNode>, scale: Float): android.graphics.Path {
    val p = android.graphics.Path()
    var cx = 0f; var cy = 0f
    var lbcx = 0f; var lbcy = 0f  // dernier ctrl cubic
    var lqcx = 0f; var lqcy = 0f  // dernier ctrl quad
    for (node in pathData) {
        when (node) {
            is PathNode.MoveTo -> { p.moveTo(node.x * scale, node.y * scale); cx = node.x; cy = node.y; lbcx = cx; lbcy = cy; lqcx = cx; lqcy = cy }
            is PathNode.RelativeMoveTo -> { p.rMoveTo(node.dx * scale, node.dy * scale); cx += node.dx; cy += node.dy; lbcx = cx; lbcy = cy; lqcx = cx; lqcy = cy }
            is PathNode.LineTo -> { p.lineTo(node.x * scale, node.y * scale); cx = node.x; cy = node.y; lbcx = cx; lbcy = cy; lqcx = cx; lqcy = cy }
            is PathNode.RelativeLineTo -> { p.rLineTo(node.dx * scale, node.dy * scale); cx += node.dx; cy += node.dy; lbcx = cx; lbcy = cy; lqcx = cx; lqcy = cy }
            is PathNode.HorizontalTo -> { p.lineTo(node.x * scale, cy * scale); cx = node.x; lbcx = cx; lbcy = cy }
            is PathNode.RelativeHorizontalTo -> { p.rLineTo(node.dx * scale, 0f); cx += node.dx; lbcx = cx; lbcy = cy }
            is PathNode.VerticalTo -> { p.lineTo(cx * scale, node.y * scale); cy = node.y; lbcx = cx; lbcy = cy }
            is PathNode.RelativeVerticalTo -> { p.rLineTo(0f, node.dy * scale); cy += node.dy; lbcx = cx; lbcy = cy }
            is PathNode.CurveTo -> {
                p.cubicTo(node.x1 * scale, node.y1 * scale, node.x2 * scale, node.y2 * scale, node.x3 * scale, node.y3 * scale)
                lbcx = node.x2; lbcy = node.y2; cx = node.x3; cy = node.y3; lqcx = cx; lqcy = cy
            }
            is PathNode.RelativeCurveTo -> {
                p.rCubicTo(node.dx1 * scale, node.dy1 * scale, node.dx2 * scale, node.dy2 * scale, node.dx3 * scale, node.dy3 * scale)
                lbcx = cx + node.dx2; lbcy = cy + node.dy2; cx += node.dx3; cy += node.dy3; lqcx = cx; lqcy = cy
            }
            is PathNode.ReflectiveCurveTo -> {
                val rx = 2 * cx - lbcx; val ry = 2 * cy - lbcy
                p.cubicTo(rx * scale, ry * scale, node.x1 * scale, node.y1 * scale, node.x2 * scale, node.y2 * scale)
                lbcx = node.x1; lbcy = node.y1; cx = node.x2; cy = node.y2; lqcx = cx; lqcy = cy
            }
            is PathNode.RelativeReflectiveCurveTo -> {
                val rx = cx - lbcx; val ry = cy - lbcy
                p.rCubicTo(rx * scale, ry * scale, node.dx1 * scale, node.dy1 * scale, node.dx2 * scale, node.dy2 * scale)
                lbcx = cx + node.dx1; lbcy = cy + node.dy1; cx += node.dx2; cy += node.dy2; lqcx = cx; lqcy = cy
            }
            is PathNode.QuadTo -> {
                p.quadTo(node.x1 * scale, node.y1 * scale, node.x2 * scale, node.y2 * scale)
                lqcx = node.x1; lqcy = node.y1; cx = node.x2; cy = node.y2; lbcx = cx; lbcy = cy
            }
            is PathNode.RelativeQuadTo -> {
                p.rQuadTo(node.dx1 * scale, node.dy1 * scale, node.dx2 * scale, node.dy2 * scale)
                lqcx = cx + node.dx1; lqcy = cy + node.dy1; cx += node.dx2; cy += node.dy2; lbcx = cx; lbcy = cy
            }
            is PathNode.ReflectiveQuadTo -> {
                val rx = 2 * cx - lqcx; val ry = 2 * cy - lqcy
                p.quadTo(rx * scale, ry * scale, node.x * scale, node.y * scale)
                lqcx = rx; lqcy = ry; cx = node.x; cy = node.y; lbcx = cx; lbcy = cy
            }
            is PathNode.RelativeReflectiveQuadTo -> {
                val rx = cx - lqcx; val ry = cy - lqcy
                p.rQuadTo(rx * scale, ry * scale, node.dx * scale, node.dy * scale)
                lqcx = cx + rx; lqcy = cy + ry; cx += node.dx; cy += node.dy; lbcx = cx; lbcy = cy
            }
            is PathNode.ArcTo -> {
                // Approximation lineTo (les icônes Material utilisent rarement les arcs)
                p.lineTo(node.arcStartX * scale, node.arcStartY * scale)
                cx = node.arcStartX; cy = node.arcStartY; lbcx = cx; lbcy = cy; lqcx = cx; lqcy = cy
            }
            is PathNode.RelativeArcTo -> {
                p.rLineTo(node.arcStartDx * scale, node.arcStartDy * scale)
                cx += node.arcStartDx; cy += node.arcStartDy; lbcx = cx; lbcy = cy; lqcx = cx; lqcy = cy
            }
            PathNode.Close -> p.close()
        }
    }
    return p
}

private fun drawVectorGroup(canvas: Canvas, group: VectorGroup, scale: Float, paint: Paint) {
    for (node in group) {
        when (node) {
            is VectorGroup -> drawVectorGroup(canvas, node, scale, paint)
            is VectorPath  -> canvas.drawPath(pathNodesToAndroidPath(node.pathData, scale), paint)
        }
    }
}

/** Dessine l'icône Material [vector] sur le canvas, centrée en (cx, cy), taille iconSize px. */
private fun drawImageVectorOnCanvas(
    canvas: Canvas, vector: ImageVector, cx: Float, cy: Float, iconSize: Float, tintColor: Int
) {
    val scale = iconSize / maxOf(vector.viewportWidth, vector.viewportHeight)
    val dx = cx - (vector.viewportWidth  * scale) / 2f
    val dy = cy - (vector.viewportHeight * scale) / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tintColor; style = Paint.Style.FILL }
    canvas.save()
    canvas.translate(dx, dy)
    drawVectorGroup(canvas, vector.root, scale, paint)
    canvas.restore()
}

private fun areaFeatures(travaux: Travaux, look: TravauxLook): List<Feature> = travaux.polygons.filter { it.size >= 3 }.map { ring ->
    Feature.fromGeometry(
        Polygon.fromLngLats(listOf(ring.map { Point.fromLngLat(it.longitude, it.latitude) })),
        JsonObject().apply { addProperty("color", look.colorHex) }
    )
}

private fun markerFeature(travaux: Travaux, look: TravauxLook): Feature = Feature.fromGeometry(
    Point.fromLngLat(travaux.centroid.longitude, travaux.centroid.latitude),
    JsonObject().apply {
        addProperty("id", travaux.id)
        addProperty("icon", look.key)
    }
)

/** Le repère d'un chantier, comme sur iOS : le disque de son avancement, le pictogramme de son type, et la gêne en haut à droite. */
private fun travauxMarkerBitmap(look: TravauxLook): Bitmap {
    val s = 80; val cx = s / 2f; val cy = s / 2f
    val baseColor = AndroidColor.parseColor(look.colorHex)
    val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val mainR = 26f
    canvas.drawCircle(cx, cy, mainR, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = baseColor; style = Paint.Style.FILL })
    canvas.drawCircle(cx, cy, mainR, Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.WHITE; style = Paint.Style.STROKE; strokeWidth = 3f
    })
    // Icône Material centrée dans le disque (22px)
    drawImageVectorOnCanvas(canvas, typeImageVector(look.type.iconKey), cx, cy, 22f, AndroidColor.WHITE)
    // Badge importance en haut-droite (identique iOS)
    when (look.importance) {
        TravauxImportance.TRES_PERTURBANT -> {
            val br = 11f; val bx = cx + 18f; val by = cy - 18f
            canvas.drawCircle(bx, by, br, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor(AppColors.error.light); style = Paint.Style.FILL
            })
            canvas.drawCircle(bx, by, br, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f
            })
            canvas.drawText("!", bx, by + 6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE; textSize = 16f; textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            })
        }
        TravauxImportance.PERTURBANT -> {
            val br = 9f; val bx = cx + 18f; val by = cy - 18f
            canvas.drawCircle(bx, by, br, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.parseColor(AppColors.warning.light); style = Paint.Style.FILL
            })
            canvas.drawCircle(bx, by, br, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = AndroidColor.WHITE; style = Paint.Style.STROKE; strokeWidth = 2f
            })
        }
        else -> {}
    }
    return bmp
}
