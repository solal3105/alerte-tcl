package com.alertetcl.android.ui.velov

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.NearMe
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Tram
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.android.ui.vehicle3d.NothingFound
import com.alertetcl.shared.design.AppColors
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.VelovFilter
import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.models.VelovPlaceKind
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.models.VelovTripField
import com.alertetcl.shared.models.VelovTripOption
import com.alertetcl.shared.models.VelovTripSearch
import com.alertetcl.shared.models.VelovTripTexts
import com.alertetcl.shared.models.VelovTripZone
import com.alertetcl.shared.models.VelovTripEnd
import com.alertetcl.shared.models.VelovForecast
import com.alertetcl.shared.models.VelovForecastMapPanel
import com.alertetcl.shared.viewmodels.VelovTripViewModel
import kotlin.math.roundToInt

// Trajet Vélo'v : recherche et fiche du trajet (parité iOS `VelovTripViews.swift`). Tout ce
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
                    message == VelovTripSearch.NOTHING_FOUND -> item { NothingFound(message) }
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
 * La fiche du trajet, posée en bas de la carte : l'arrivée et d'où l'on part, la barre d'heure du départ
 * (quand la prévision existe, [forecastAvailable]), l'heure d'arrivée, puis une vue par bout du trajet,
 * « Départ » et « Arrivée » ([zone]). Chacune dit en une phrase l'état des stations proches à l'heure où
 * l'on y sera et liste la station retenue puis les plus proches ; en toucher une la choisit. La carte
 * montre la même zone. [originEpochMs] est l'heure du relevé des stations, [filter] le filtre de la carte.
 */
@Composable
fun VelovTripCard(
    trip: VelovTripViewModel,
    originEpochMs: Long?,
    forecastAvailable: Boolean,
    filter: VelovFilter,
    position: VelovPlace?,
    zone: VelovTripZone,
    onZone: (VelovTripZone) -> Unit,
    modifier: Modifier = Modifier
) {
    val draft by trip.draft.collectAsState()
    val plan by trip.plan.collectAsState()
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
        if (forecastAvailable && originEpochMs != null) VelovTripDepartureBar(trip, originEpochMs)
        val shown = plan
        val found = shown?.trip
        when {
            shown == null -> Box(modifier = Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
            }
            found != null -> {
                Text(found.timing, style = MaterialTheme.typography.bodyMedium, color = secondary)
                VelovTripZonePicker(zone, onZone)
                VelovTripEndView(found.end(zone), VelovTripTexts.symbol(zone, filter)) { trip.choose(zone, it) }
            }
            else -> shown.problem?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = secondary) }
        }
    }
}

/**
 * « Heure de départ » et la barre d'heure, posée à plat dans la fiche : n'importe quel quart d'heure des
 * prochaines 24 h. L'échéance est lue ici : à chaque cran, seule la barre se recompose.
 */
@Composable
private fun VelovTripDepartureBar(trip: VelovTripViewModel, origin: Long) {
    val step by trip.departureStep.collectAsState()
    val steps = VelovForecast.STEP_COUNT
    val panel = remember(origin, step) { VelovForecastMapPanel.at(origin, step) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(VelovTripTexts.LEAVE_AT, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        VelovTimeBar(
            panel = panel,
            position = { step.toFloat() / steps },
            onPosition = { trip.selectDeparture((it * steps).roundToInt()) },
            onReset = { trip.selectDeparture(0) },
            modifier = Modifier.fillMaxWidth(),
            framed = false
        )
    }
}

/** « Départ » ou « Arrivée » : deux segments dans une capsule, le choisi sur le fond des barres de la carte. */
@Composable
private fun VelovTripZonePicker(zone: VelovTripZone, onZone: (VelovTripZone) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp)
            .clip(CircleShape)
            .background(Tokens.neutralFill)
            .padding(3.dp)
    ) {
        VelovTripZone.entries.forEach { option ->
            val chosen = option == zone
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .then(if (chosen) Modifier.background(Tokens.mapChrome) else Modifier)
                    .semantics { selected = chosen }
                    .clickable(role = Role.Tab) { onZone(option) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    VelovTripTexts.zone(option),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Un bout du trajet : le bilan de ses stations, la retenue puis les plus proches avec le marqueur de la
 * carte ([symbol]), et pourquoi les plus proches ont été écartées.
 */
@Composable
private fun VelovTripEndView(end: VelovTripEnd, symbol: VelovFilter, onChoose: (VelovStation) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(end.summary, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Tokens.neutralFill)) {
            end.listed.forEachIndexed { index, option ->
                if (index > 0) HorizontalDivider(modifier = Modifier.padding(start = 64.dp), color = Tokens.neutralBorder)
                VelovTripOptionRow(option, symbol) { onChoose(option.station) }
            }
        }
        end.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun VelovTripOptionRow(option: VelovTripOption, symbol: VelovFilter, onClick: () -> Unit) {
    val isDark = isSystemInDarkTheme()
    val hex = AppColors.parkingAvailability(option.availability).hex(isDark)
    val marker = remember(option.label, hex, symbol) { velovMarkerBitmap(option.label, hex, symbol).asImageBitmap() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) { selected = option.chosen }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(modifier = Modifier.width(38.dp), contentAlignment = Alignment.Center) {
            Image(marker, contentDescription = null)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(option.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(option.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (option.chosen) Icon(Icons.Filled.Check, null, tint = Tokens.accent)
    }
}
