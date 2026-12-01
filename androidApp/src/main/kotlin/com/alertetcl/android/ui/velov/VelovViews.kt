package com.alertetcl.android.ui.velov

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.ElectricBike
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.PedalBike
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alertetcl.android.ui.components.SheetHeader
import com.alertetcl.android.ui.components.glass
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovStationCard
import com.alertetcl.shared.models.VelovTexts
import com.alertetcl.shared.viewmodels.VelovStationSelection

/**
 * Les filtres de la carte Vélo'v, en capsules sous la recherche : ce que chaque station compte, tous ses
 * vélos, ses vélos classiques, ses vélos électriques ou ses places libres (parité iOS `VelovFilterChips`).
 */
@Composable
fun VelovFilterChips(selected: VelovFilter, onSelect: (VelovFilter) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 2.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        VelovFilter.ordered.forEach { filter ->
            val active = filter == selected
            Box(
                modifier = Modifier
                    .height(36.dp)
                    .glass(CircleShape)
                    .background(if (active) Tokens.accent else Color.Transparent)
                    .selectable(selected = active, role = Role.RadioButton, onClick = { onSelect(filter) })
                    .semantics { contentDescription = filter.caption }
                    .padding(horizontal = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    filter.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Le même choix dans la fiche complète d'une station, déjà posée sur une surface : une barre pleine
 * réduite aux titres. Le changer ici le change aussi sur la carte.
 */
@Composable
fun VelovFilterBar(selected: VelovFilter, onSelect: (VelovFilter) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .semantics { contentDescription = VelovTexts.FILTER_LABEL }
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        VelovFilter.ordered.forEach { filter ->
            val active = filter == selected
            Text(
                filter.title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) Tokens.accent else Color.Transparent)
                    .selectable(selected = active, role = Role.RadioButton, onClick = { onSelect(filter) })
                    .padding(vertical = 9.dp),
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Pictogramme d'un filtre : un cycliste pour tous les vélos, un vélo, un vélo électrique, un P pour les places. */
internal fun velovFilterIcon(filter: VelovFilter): ImageVector = when (filter) {
    VelovFilter.ALL -> Icons.Filled.DirectionsBike
    VelovFilter.MECHANICAL -> Icons.Filled.PedalBike
    VelovFilter.ELECTRIC -> Icons.Filled.ElectricBike
    VelovFilter.STANDS -> Icons.Filled.LocalParking
}

/** Ouvre l'itinéraire à pied jusqu'à une station dans l'application de cartes (Google Maps, ou le navigateur). */
internal fun openWalkingDirections(context: Context, station: VelovStation) {
    val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${station.lat},${station.lng}&travelmode=walking")
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
}

/**
 * Fiche complète d'une station Vélo'v, ouverte par « Détails » : son nom et la marche depuis la position,
 * une tuile de son état réel ([VelovNowTile]), ce qui y est prévu dans les 24 heures
 * ([VelovForecastSection] : graphique et repère, dès l'ouverture), l'itinéraire à pied. Sans prévision à
 * montrer (modèle absent ou plus confirmé, station fermée ou inconnue du modèle), il ne reste que l'état
 * réel et l'itinéraire, sans mention de la prévision.
 *
 * Le filtre est celui de la carte : le changer ici le change aussi sur la carte. [initialStep] est
 * l'échéance de la barre d'heure à l'ouverture ; elle n'appartient ensuite qu'à la fiche. Toucher une
 * station voisine ([onOpenNeighbour]) la montre à la même échéance, avec une flèche pour revenir ([onBack]).
 */
@Composable
fun VelovStationSheet(
    selection: VelovStationSelection,
    filter: VelovFilter,
    onFilter: (VelovFilter) -> Unit,
    initialStep: Int,
    here: LatLng?,
    onOpenNeighbour: (VelovStation) -> Unit,
    onBack: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val station = selection.station
    val showsForecast = selection.forecast != null || selection.forecastPending
    // Avec une prévision, la hauteur est fixe : la feuille tient par le bas, et sans cela le graphique
    // remonterait sous le doigt chaque fois que « Plus sûr à côté » apparaît pendant que le repère glisse.
    val height = if (showsForecast) Modifier.fillMaxHeight(0.92f) else Modifier
    Column(modifier = height.verticalScroll(rememberScrollState())) {
        SheetHeader(
            title = station.displayName,
            subtitle = VelovStationCard.subtitle(station, here).takeIf { it.isNotEmpty() },
            onClose = onClose,
            leading = if (selection.hasPrevious) {
                {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Revenir à la station précédente")
                    }
                }
            } else null
        )
        Column(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            VelovNowTile(station)
            if (showsForecast) VelovForecastSection(selection.forecast, filter, onFilter, initialStep, onOpenNeighbour)
            Button(onClick = { openWalkingDirections(context, station) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.DirectionsWalk, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Itinéraire à pied")
            }
        }
    }
}

/**
 * L'état réel de la station, sur la fiche compacte comme sur la fiche complète : vélos classiques, vélos
 * électriques et places libres côte à côte, chacun en pictogramme et nombre avec son mot dessous, ou
 * « Station fermée ». Un aplat, jamais du verre : la fiche compacte en est déjà.
 */
@Composable
internal fun VelovNowTile(station: VelovStation) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Tokens.neutralFill)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!station.open) {
            Text(
                station.stateText,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
            )
        } else VelovFilter.detailed.forEachIndexed { rank, filter ->
            if (rank > 0) VerticalDivider(modifier = Modifier.height(36.dp))
            val count = station.shownCount(filter)
            Column(
                modifier = Modifier.weight(1f).semantics(mergeDescendants = true) { },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(velovFilterIcon(filter), null, modifier = Modifier.size(18.dp))
                    Text(count.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1)
                }
                Text(VelovTexts.unit(filter, count), style = MaterialTheme.typography.bodyMedium, color = secondary, maxLines = 1)
            }
        }
    }
}

/**
 * La fiche compacte d'une station, posée en bas de la carte au toucher, la carte restant visible
 * au-dessus ([VelovStationCard], module partagé) : le nom, l'état du moment (ou, quand la barre d'heure
 * est ailleurs, ce qui y est prévu à [step]), les 24 heures en bande colorée et la période à risque, puis
 * « À pied » et « Partir d'ici ». Glissée vers le haut ou « Détails », elle ouvre la fiche complète ;
 * vers le bas, elle se ferme.
 */
@Composable
fun VelovStationCompactCard(
    selection: VelovStationSelection,
    filter: VelovFilter,
    step: Int,
    here: LatLng?,
    onClose: () -> Unit,
    onDetails: () -> Unit,
    onStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val station = selection.station
    val forecast = selection.forecast
    val panel = remember(forecast, filter) { forecast?.panel(filter) }
    val readout = remember(forecast, filter, step) { forecast?.takeIf { step > 0 }?.readout(filter, step) }
    val close by rememberUpdatedState(onClose)
    val details by rememberUpdatedState(onDetails.takeIf { panel != null })
    val dragged = remember { mutableFloatStateOf(0f) }
    Column(
        modifier = modifier
            .velovBottomCard()
            .pointerInput(Unit) {
                val reach = 60.dp.toPx()
                detectVerticalDragGestures(
                    onDragStart = { dragged.floatValue = 0f },
                    onDragEnd = {
                        if (dragged.floatValue > reach) close()
                        if (dragged.floatValue < -reach) details?.invoke()
                    }
                ) { change, amount ->
                    change.consume()
                    dragged.floatValue += amount
                }
            },
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            VelovStationTitle(station, here, Modifier.weight(1f))
            VelovCloseButton(VelovStationCard.CLOSE, onClose)
        }
        if (readout != null) {
            Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Tokens.neutralFill).padding(vertical = 14.dp)) {
                VelovReadout(rememberUpdatedState(readout))
            }
        } else {
            VelovNowTile(station)
        }
        if (panel != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        VelovStationCard.NEXT_HOURS,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDetails, contentPadding = PaddingValues(horizontal = 8.dp)) {
                        Text(VelovStationCard.DETAILS, fontWeight = FontWeight.SemiBold)
                    }
                }
                VelovChanceBand(panel.trackLevels)
                VelovTickRow(panel.ticks)
                panel.risk?.let { VelovRiskRow(it, Modifier.padding(top = 4.dp)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(onClick = { openWalkingDirections(context, station) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.DirectionsWalk, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(VelovStationCard.WALK, maxLines = 1)
            }
            Button(
                onClick = onStart,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = Tokens.accent, contentColor = Color.White)
            ) {
                Icon(Icons.Filled.Directions, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(VelovStationCard.START_HERE, maxLines = 1)
            }
        }
    }
}

/** Le nom d'une station et, dessous, la marche depuis la position et sa taille (« 3 min à pied · 24 bornes »). */
@Composable
private fun VelovStationTitle(station: VelovStation, here: LatLng?, modifier: Modifier) {
    val subtitle = VelovStationCard.subtitle(station, here)
    Column(modifier = modifier.semantics(mergeDescendants = true) { }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(station.displayName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2)
        if (subtitle.isNotEmpty()) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/**
 * La croix ronde qui ferme une fiche posée sur la carte, ou ramène la barre d'heure à « Maintenant ».
 * Sans [onClick], elle ne répond pas et les lecteurs d'écran l'ignorent : la barre d'heure la garde
 * effacée à sa place.
 */
@Composable
internal fun VelovCloseButton(label: String, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val action = if (onClick != null) {
        Modifier.clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }
    } else {
        Modifier.clearAndSetSemantics { }
    }
    Box(
        modifier = modifier.size(32.dp).clip(CircleShape).background(Tokens.neutralFill).then(action),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Filled.Close, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
    }
}

/**
 * Une fiche posée en bas de la carte Vélo'v (station, trajet) : du verre, une poignée en haut. Elle garde
 * les gestes qui commencent sur elle : la carte dessous ne bouge pas.
 */
@Composable
internal fun Modifier.velovBottomCard(): Modifier {
    val grabber = Tokens.neutralBorder
    return this
        .fillMaxWidth()
        .glass(RoundedCornerShape(30.dp), alpha = 0.92f)
        .pointerInput(Unit) { detectVerticalDragGestures { _, _ -> } }
        .drawBehind {
            val width = 36.dp.toPx()
            val height = 5.dp.toPx()
            drawRoundRect(grabber, Offset((size.width - width) / 2, 8.dp.toPx()), Size(width, height), CornerRadius(height / 2))
        }
        .padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 18.dp)
}
