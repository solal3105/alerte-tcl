package com.alertetcl.android.ui.city

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.TwoWheeler
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.alertetcl.android.ui.components.PictureAndText
import com.alertetcl.android.ui.components.glass
import com.alertetcl.android.ui.film.FilmView
import com.alertetcl.android.ui.map.lastUserPlace
import com.alertetcl.android.ui.map.mapStyleBuilder
import com.alertetcl.android.ui.map.openStill
import com.alertetcl.android.ui.map.rememberManagedMapView
import com.alertetcl.android.ui.parking.ParkingScreen
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.android.ui.travaux.TravauxScreen
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.MapOpening
import com.alertetcl.shared.models.CityTile
import org.maplibre.android.tile.TileOperation

/**
 * Onglet « Autour de moi » : un accueil à tuiles de verre posées sur une carte immobile (stationnement et
 * chantiers, avec leurs chiffres en direct), puis la carte de la tuile choisie sous une capsule de
 * retour ; le geste retour du système ramène aussi à l'accueil. Les Vélo'v ont leur onglet.
 */
@Composable
fun CityScreen() {
    var chosenName by rememberSaveable { mutableStateOf<String?>(null) }
    val chosen = chosenName?.let { CityTile.valueOf(it) }
    BackHandler(enabled = chosen != null) { chosenName = null }
    if (chosen == null) {
        CityChooser(onChoose = { chosenName = it.name })
        return
    }
    val header: @Composable () -> Unit = { CityHeader(tile = chosen, onBack = { chosenName = null }) }
    val type = chosen.parkingType
    if (type == null) TravauxScreen(header) else ParkingScreen(type, header)
}

/**
 * Accueil : la carte de la ville, immobile, sous un voile ; les tuiles de verre par-dessus, deux par
 * rangée, une tuile seule dans sa rangée prenant toute la largeur.
 */
@Composable
private fun CityChooser(onChoose: (CityTile) -> Unit) {
    val tiles = CityTile.all
    // La tuile dont le film passe : un seul bouge à la fois.
    var playing by remember { mutableStateOf(tiles.first()) }
    @Composable
    fun Tile(tile: CityTile, modifier: Modifier, wide: Boolean) =
        CityTileCard(tile, modifier, wide, isPlaying = tile == playing, onEnd = { playing = tile.next }) { onChoose(tile) }

    Box(modifier = Modifier.fillMaxSize()) {
        MapBackdrop()
        val background = MaterialTheme.colorScheme.background
        Box(
            modifier = Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(background.copy(alpha = 0.45f), background.copy(alpha = 0.92f)))
            )
        )
        Column(
            modifier = Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Autour de moi", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            tiles.filter { it.parkingType != null }.chunked(2).forEach { row ->
                if (row.size == 1) {
                    Tile(row.first(), Modifier.fillMaxWidth(), wide = true)
                } else Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    row.forEach { Tile(it, Modifier.weight(1f).fillMaxHeight(), wide = false) }
                }
            }
            tiles.filter { it.parkingType == null }.forEach { Tile(it, Modifier.fillMaxWidth(), wide = true) }
            Spacer(Modifier.height(96.dp))
        }
    }
}

/** L'image de la ville derrière les tuiles, prise autour de [center] et gardée tant que l'application est ouverte. */
private class CityPicture(val isDark: Boolean, val center: LatLng, val image: ImageBitmap)

private var cityPicture by mutableStateOf<CityPicture?>(null)

/**
 * La ville en fond, autour de notre position si elle est connue : une carte sans gestes, que son image remplace dès qu'elle est dessinée.
 * Vivante, elle ajoutait sa mémoire à celle de la tuile ouverte, et se refaisait à chaque retour.
 */
@Composable
private fun MapBackdrop() {
    val context = LocalContext.current
    val isDark = isSystemInDarkTheme()
    val here = remember { lastUserPlace(context) }
    val taken = cityPicture?.takeIf { it.isDark == isDark && MapOpening.stillShows(it.center, here) }
    if (taken != null) {
        Image(taken.image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        return
    }
    val center = MapOpening.pictureCenter(here)
    val mapView = rememberManagedMapView()
    AndroidView(
        factory = {
            mapView.also { mv ->
                // Une seule fois, et pas s'il lui manque un morceau : elle reste alors vivante, et se complète d'elle-même
                var canBeTaken = true
                mv.addOnTileActionListener { action, _, _, _, _, _, _ -> if (action == TileOperation.Error) canBeTaken = false }
                mv.getMapAsync { map ->
                    openStill(map, center)
                    map.setStyle(mapStyleBuilder(isSatellite = false, isDark = isDark))
                    mv.addOnDidBecomeIdleListener {
                        if (canBeTaken) map.snapshot { cityPicture = CityPicture(isDark, center, it.asImageBitmap()) }
                        canBeTaken = false
                    }
                }
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}

/** Une tuile : la mascotte en situation ([CityTile.film]), et ce qu'on trouve derrière. */
@Composable
private fun CityTileCard(tile: CityTile, modifier: Modifier, wide: Boolean, isPlaying: Boolean, onEnd: () -> Unit, onClick: () -> Unit) {
    Box(modifier = modifier.glass(RoundedCornerShape(28.dp), alpha = 0.86f).clickable { onClick() }.padding(18.dp)) {
        if (wide) {
            PictureAndText(picture = { FilmView(tile.film, isPlaying = isPlaying, onEnd = onEnd) }) { TileTexts(tile) }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                FilmView(tile.film, Modifier.align(Alignment.CenterHorizontally), isPlaying, onEnd)
                TileTexts(tile)
            }
        }
    }
}

@Composable
private fun TileTexts(tile: CityTile) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(tile.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(tile.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Capsule en verre en haut de la carte : la tuile affichée, un toucher ramène à l'accueil. */
@Composable
private fun CityHeader(tile: CityTile, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .glass(RoundedCornerShape(50), alpha = 0.78f)
            .clickable { onBack() }
            .padding(start = 10.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour à l'accueil", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        Box(Modifier.size(28.dp).background(Tokens.accent.copy(alpha = 0.12f), CircleShape), contentAlignment = Alignment.Center) {
            Icon(tileIcon(tile), null, tint = Tokens.accent, modifier = Modifier.size(16.dp))
        }
        Text(tile.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}

private fun tileIcon(tile: CityTile): ImageVector = when (tile) {
    CityTile.PARKING_CAR -> Icons.Filled.DirectionsCar
    CityTile.BIKE_RACKS  -> Icons.Filled.DirectionsBike
    CityTile.MOTO        -> Icons.Filled.TwoWheeler
    CityTile.TRAVAUX     -> Icons.Filled.Build
}
