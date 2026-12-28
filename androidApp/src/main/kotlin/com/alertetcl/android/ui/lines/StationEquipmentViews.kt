package com.alertetcl.android.ui.lines

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Elevator
import androidx.compose.material.icons.filled.Escalator
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.components.StopSheetDivider
import com.alertetcl.android.ui.components.StopSheetRow
import com.alertetcl.android.ui.components.WhileShown
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.models.EquipmentNotice
import com.alertetcl.shared.models.StationLifts
import com.alertetcl.shared.models.StationNews
import com.alertetcl.shared.models.StopEquipment
import com.alertetcl.shared.network.PhoneNetwork
import com.alertetcl.shared.services.StationNewsService
import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

// Ascenseurs et escaliers mécaniques hors service. Tout ce qui s'écrit vient de [StationNews] (module partagé). Règles dans DESIGN.md
// (« Ascenseurs et escaliers mécaniques »). Parité iOS : StationEquipmentViews.swift.

/** Les équipements hors service, tenus à jour tant que l'écran se voit ; sans réponse, la dernière lecture reste. */
@Composable
internal fun rememberStationNews(): StationNews? {
    var news by remember { mutableStateOf<StationNews?>(null) }
    WhileShown {
        while (true) {
            try {
                news = StationNewsService.shared.fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.debug("Équipements non relus (${e.message})")
            }
            delay(PhoneNetwork.pauseMs(60_000))
        }
    }
    return news
}

/** Sous le nom d'un arrêt, quand un ascenseur y est hors service : le toucher mène à ce qu'on en sait, sous les passages. */
@Composable
internal fun StopLiftAlert(text: String, onShowDetails: () -> Unit) {
    Row(
        modifier = Modifier.padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClickLabel = "Afficher les détails", onClick = onShowDetails)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        EquipmentSymbol(isLift = true)
        Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
    }
}

/** Sous les passages d'un arrêt : ses ascenseurs hors service, puis ses escaliers mécaniques, repliés. */
@Composable
internal fun StopEquipmentCard(equipment: StopEquipment) {
    Surface(shape = MaterialTheme.shapes.large, color = linesCardColor, modifier = Modifier.fillMaxWidth()) {
        Column {
            equipment.lifts.forEachIndexed { index, notice ->
                if (index > 0) StopSheetDivider()
                StopSheetRow(mark = { EquipmentSymbol(isLift = true) }) { EquipmentNoticeText(notice) }
            }
            equipment.escalatorsTitle?.let { title ->
                if (equipment.lifts.isNotEmpty()) StopSheetDivider()
                Unfolding(title = { modifier, chevron ->
                    StopSheetRow(modifier, mark = { EquipmentSymbol(isLift = false) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            chevron()
                        }
                    }
                }) {
                    equipment.escalators.forEach { notice -> StopSheetRow { EquipmentNoticeText(notice) } }
                }
            }
        }
    }
}

/** Une rangée qui en déplie d'autres : [title] reçoit ce qui la rend touchable et son chevron. */
@Composable
private fun Unfolding(title: @Composable (Modifier, chevron: @Composable () -> Unit) -> Unit, details: @Composable () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (isOpen) 180f else 0f, label = "chevron")
    title(Modifier.clickable { isOpen = !isOpen }.semantics { stateDescription = if (isOpen) "Détails affichés" else "Détails masqués" }) {
        Icon(Icons.Filled.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.rotate(turn))
    }
    AnimatedVisibility(isOpen) { Column { details() } }
}

/** Un équipement hors service : ce qu'il relie, quand il revient et comment s'en passer. */
@Composable
private fun EquipmentNoticeText(notice: EquipmentNotice) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        notice.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
        notice.place?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        notice.back?.let { EquipmentNote(it) }
        notice.advice.forEach { advice ->
            EquipmentNote(advice.label, Modifier.padding(top = 7.dp))
            Text(advice.text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun EquipmentNote(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

/** Sur la page d'une ligne : ses stations dont un ascenseur est hors service ; en toucher une dit lequel et comment s'en passer. */
@Composable
internal fun LineLiftsSection(stations: List<StationLifts>) {
    if (stations.isEmpty()) return
    LinesSectionTitle(StationNews.LINE_TITLE)
    LinesCard {
        stations.forEachIndexed { index, station ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Unfolding(title = { modifier, chevron ->
                Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(station.station, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        station.note?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    chevron()
                }
            }) {
                Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    station.notices.forEach { EquipmentNoticeText(it) }
                }
            }
        }
    }
}

@Composable
private fun EquipmentSymbol(isLift: Boolean) {
    Icon(if (isLift) Icons.Filled.Elevator else Icons.Filled.Escalator, contentDescription = null, tint = Tokens.warning, modifier = Modifier.size(20.dp))
}
