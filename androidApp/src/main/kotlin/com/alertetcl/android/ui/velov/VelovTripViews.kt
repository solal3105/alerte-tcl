package com.alertetcl.android.ui.velov

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tram
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.alertetcl.android.ui.components.SheetHeader
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.models.VelovPlaceKind
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovTrip
import com.alertetcl.shared.models.VelovTripField
import com.alertetcl.shared.models.VelovTripOption
import com.alertetcl.shared.models.VelovTripSearch
import com.alertetcl.shared.models.VelovTripStop
import com.alertetcl.shared.models.VelovTripTexts
import com.alertetcl.shared.viewmodels.VelovTripViewModel

// Trajet Vélo'v : recherche, fiche du trajet, autres stations (parité iOS `VelovTripViews.swift`). Tout ce
// qui s'écrit et se choisit vient du module partagé (`VelovTripSearch`, `VelovTripTexts`, `VelovTrip`,
// `VelovTripDraft`) ; ces vues ne font que dessiner l'état de `VelovTripViewModel`.

/**
 * « Où allez-vous ? » : le départ et l'arrivée, l'un sous l'autre, et ce que le texte tapé trouve, les
 * lieux de la recherche d'adresses d'abord, les stations Vélo'v ensuite. [position] est la position comme
 * départ possible, [here] celle d'où se mesure la distance de chaque lieu ; null quand elle n'est pas connue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VelovTripSearchSheet(trip: VelovTripViewModel, position: VelovPlace?, here: LatLng?) {
    val draft by trip.draft.collectAsState()
    val query by trip.query.collectAsState()
    val places by trip.places.collectAsState()
    val stations by trip.stations.collectAsState()
    val looking by trip.isLooking.collectAsState()
    val failed by trip.searchFailed.collectAsState()
    val typed = query.trim()
    // Ce que dit la recherche quand elle n'a rien à proposer : la position inconnue, la recherche
    // d'adresses qui ne répond pas, ou rien à ce nom.
    val message = when {
        draft.field == VelovTripField.FROM && draft.from == null && position == null && query.isEmpty() -> VelovTripSearch.NO_POSITION
        failed -> VelovTripSearch.SEARCH_FAILED
        typed.length >= VelovTripSearch.MIN_QUERY_LENGTH && !looking && places.isEmpty() && stations.isEmpty() -> VelovTripSearch.NOTHING_FOUND
        else -> null
    }
    ModalBottomSheet(
        onDismissRequest = trip::cancelSearch,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        contentWindowInsets = { WindowInsets.navigationBars }
    ) {
        Column(modifier = Modifier.fillMaxHeight(0.92f).imePadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(VelovTripSearch.TITLE, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = trip::cancelSearch) { Text(VelovTripSearch.CANCEL, fontWeight = FontWeight.SemiBold) }
            }
            VelovTripFields(trip, draft.field, draft.from, draft.to, query)
            LazyColumn(modifier = Modifier.weight(1f).padding(top = 8.dp)) {
                if (draft.field == VelovTripField.FROM && draft.from?.kind != VelovPlaceKind.POSITION && position != null) {
                    item { VelovPlaceRow(position, null) { trip.choose(position) } }
                }
                if (places.isNotEmpty()) {
                    item { VelovSearchSection(VelovTripSearch.PLACES) }
                    items(places) { place -> VelovPlaceRow(place, VelovTripSearch.detail(place, here)) { trip.choose(place) } }
                }
                if (stations.isNotEmpty()) {
                    item { VelovSearchSection(VelovTripSearch.STATIONS) }
                    items(stations, key = { it.id }) { station ->
                        val place = VelovPlace.station(station)
                        VelovPlaceRow(place, VelovTripSearch.detail(place, here, station)) { trip.choose(place) }
                    }
                }
                when {
                    message != null -> item {
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
                        )
                    }
                    looking && places.isEmpty() -> item {
                        Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                        }
                    }
                }
            }
        }
    }
}

/** Le départ et l'arrivée : le bout en cours de recherche est un champ, l'autre un texte qui y passe. */
@Composable
private fun VelovTripFields(trip: VelovTripViewModel, field: VelovTripField, from: VelovPlace?, to: VelovPlace?, query: String) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(field) { runCatching { focus.requestFocus() } }
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Tokens.neutralFill)
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            VelovTripFieldRow(VelovTripField.FROM, from, field, query, focus, trip)
            HorizontalDivider(modifier = Modifier.padding(start = 40.dp), color = Tokens.neutralBorder)
            VelovTripFieldRow(VelovTripField.TO, to, field, query, focus, trip)
        }
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = trip::swap)
                .semantics { contentDescription = VelovTripSearch.SWAP },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.SwapVert, null, tint = Tokens.accent)
        }
    }
}

@Composable
private fun VelovTripFieldRow(
    field: VelovTripField,
    place: VelovPlace?,
    editing: VelovTripField,
    query: String,
    focus: FocusRequester,
    trip: VelovTripViewModel
) {
    val placeholder = if (field == VelovTripField.FROM) VelovTripSearch.FROM_PLACEHOLDER else VelovTripSearch.TO_PLACEHOLDER
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(modifier = Modifier.width(26.dp), contentAlignment = Alignment.Center) {
            when {
                field == VelovTripField.TO -> Icon(Icons.Filled.Place, null, tint = Tokens.error)
                place?.kind == VelovPlaceKind.STATION -> Icon(Icons.Filled.DirectionsBike, null, tint = Tokens.accent)
                else -> Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(Tokens.accent.copy(alpha = 0.25f), CircleShape)
                        .padding(3.dp)
                        .background(Tokens.accent, CircleShape)
                )
            }
        }
        if (editing == field) {
            BasicTextField(
                value = query,
                onValueChange = trip::updateQuery,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(Tokens.accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.weight(1f).focusRequester(focus),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = secondary, maxLines = 1)
                        inner()
                    }
                }
            )
        } else {
            Text(
                place?.name ?: placeholder,
                style = MaterialTheme.typography.bodyLarge,
                color = if (place == null) secondary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.weight(1f).clickable(role = Role.Button) { trip.edit(field) }.padding(vertical = 14.dp)
            )
        }
    }
}

@Composable
private fun VelovSearchSection(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)
    )
}

/** Un lieu proposé : son pictogramme, son nom et ce qui le situe (« Lyon 3e · 2,7 km »). */
@Composable
private fun VelovPlaceRow(place: VelovPlace, detail: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        VelovPlaceIcon(place.kind)
        Column(modifier = Modifier.weight(1f)) {
            Text(place.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

/** Le disque d'un lieu proposé : la position, un arrêt de transport, un lieu ou une station Vélo'v. */
@Composable
private fun VelovPlaceIcon(kind: VelovPlaceKind) {
    val (icon, fill) = when (kind) {
        VelovPlaceKind.POSITION -> Icons.Filled.NearMe to Tokens.accent
        VelovPlaceKind.TRANSPORT -> Icons.Filled.Tram to Tokens.neutral
        VelovPlaceKind.STATION -> Icons.Filled.DirectionsBike to Tokens.error
        VelovPlaceKind.PLACE -> Icons.Filled.Place to Tokens.error
    }
    Box(modifier = Modifier.size(36.dp).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(18.dp))
    }
}

// ── Fiche du trajet ──────────────────────────────────────────────────────────

/**
 * La fiche du trajet, posée en bas de la carte : l'arrivée et d'où l'on part, l'heure de départ et
 * d'arrivée, la station où prendre un vélo, le temps à vélo, la station où le rendre, la phrase qui dit
 * pourquoi d'autres stations plus proches ont été écartées, puis « Autres stations » et « Y aller à pied ».
 * [originEpochMs] est l'heure du relevé des stations ; sans [forecastAvailable], seul un départ immédiat a
 * un sens et le choix de l'heure disparaît. [filter] est celui de la carte.
 */
@Composable
fun VelovTripCard(
    trip: VelovTripViewModel,
    originEpochMs: Long?,
    forecastAvailable: Boolean,
    filter: VelovFilter,
    position: VelovPlace?,
    onOptions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val draft by trip.draft.collectAsState()
    val plan by trip.plan.collectAsState()
    val step by trip.departureStep.collectAsState()
    val context = LocalContext.current
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = modifier.velovBottomCard(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // L'arrivée en titre, d'où l'on part dessous ; les toucher rouvre la recherche.
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f).clickable { trip.beginSearch(position) }, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(draft.to?.name.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 2)
                draft.from?.let { Text(VelovTripTexts.from(it), style = MaterialTheme.typography.bodyMedium, color = secondary, maxLines = 1) }
            }
            VelovCloseButton(VelovTripTexts.CLOSE, trip::close)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            originEpochMs?.let { origin -> VelovDepartureChoice(trip, origin, step, forecastAvailable) }
            plan?.trip?.let { Text(it.arrivalTime, style = MaterialTheme.typography.bodyMedium, color = secondary, maxLines = 1) }
        }
        val shown = plan
        val found = shown?.trip
        when {
            shown == null -> Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
            }
            found != null -> {
                VelovTripLegs(found, filter)
                found.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = secondary) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = onOptions, modifier = Modifier.weight(1f)) {
                        Icon(Icons.AutoMirrored.Filled.List, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(VelovTripTexts.OTHER_STATIONS, maxLines = 1)
                    }
                    Button(
                        onClick = { openWalkingDirections(context, found.departure.station) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Tokens.accent, contentColor = Color.White)
                    ) {
                        Icon(Icons.Filled.DirectionsWalk, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(VelovTripTexts.WALK_THERE, maxLines = 1)
                    }
                }
            }
            else -> shown?.problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = secondary) }
        }
    }
}

/** L'heure de départ : un menu des prochains quarts d'heure quand la prévision existe, un texte sinon. */
@Composable
private fun VelovDepartureChoice(trip: VelovTripViewModel, origin: Long, step: Int, forecastAvailable: Boolean) {
    val label = VelovTripTexts.departure(origin, step)
    if (!forecastAvailable) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(CircleShape)
                .background(Tokens.neutralFill)
                .clickable(role = Role.Button) { expanded = true }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Filled.AccessTime, null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Icon(Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            VelovTripTexts.departures(origin).forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        expanded = false
                        trip.selectDeparture(option.step)
                    }
                )
            }
        }
    }
}

/** Prendre, rouler, rendre : chaque station avec son marqueur de carte. */
@Composable
private fun VelovTripLegs(found: VelovTrip, filter: VelovFilter) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Tokens.neutralFill).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        VelovTripStopRow(found.departure, VelovTripTexts.departureSymbol(filter))
        HorizontalDivider(modifier = Modifier.padding(start = 52.dp), color = Tokens.neutralBorder)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(modifier = Modifier.width(38.dp), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.DirectionsBike, null, tint = secondary)
            }
            Text(found.ride, style = MaterialTheme.typography.bodyMedium, color = secondary)
        }
        HorizontalDivider(modifier = Modifier.padding(start = 52.dp), color = Tokens.neutralBorder)
        VelovTripStopRow(found.arrival, VelovFilter.STANDS)
    }
}

@Composable
private fun VelovTripStopRow(stop: VelovTripStop, filter: VelovFilter) {
    val isDark = isSystemInDarkTheme()
    val hex = AppColors.parkingAvailability(stop.availability).hex(isDark)
    val marker = remember(stop.label, hex, filter) { velovMarkerBitmap(stop.label, hex, filter).asImageBitmap() }
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(modifier = Modifier.width(38.dp), contentAlignment = Alignment.Center) {
            Image(marker, contentDescription = null)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(stop.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(stop.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ── Autres stations ──────────────────────────────────────────────────────────

/**
 * « Autres stations » : les stations proches du départ puis de l'arrivée, la plus proche d'abord, celle
 * du trajet cochée. En choisir une refait le trajet avec elle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VelovTripOptionsSheet(found: VelovTrip, onDeparture: (VelovStation) -> Unit, onArrival: (VelovStation) -> Unit, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        contentWindowInsets = { WindowInsets.navigationBars }
    ) {
        SheetHeader(title = VelovTripTexts.OTHER_STATIONS, onClose = onDismiss)
        LazyColumn {
            item { VelovSearchSection(VelovTripTexts.TAKE_SECTION) }
            items(found.departures, key = { "d${it.station.id}" }) { option ->
                VelovTripOptionRow(option) {
                    onDeparture(option.station)
                    onDismiss()
                }
            }
            item { VelovSearchSection(VelovTripTexts.RETURN_SECTION) }
            items(found.arrivals, key = { "a${it.station.id}" }) { option ->
                VelovTripOptionRow(option) {
                    onArrival(option.station)
                    onDismiss()
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun VelovTripOptionRow(option: VelovTripOption, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { selected = option.chosen }
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .background(Tokens.parkingAvailability(option.availability), CircleShape)
                .border(2.dp, Color.White, CircleShape)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(option.station.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(option.detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (option.chosen) Icon(Icons.Filled.Check, null, tint = Tokens.accent)
    }
}
