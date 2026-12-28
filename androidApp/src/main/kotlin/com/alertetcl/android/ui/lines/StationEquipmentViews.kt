package com.alertetcl.android.ui.lines

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
                if (index > 0) EquipmentDivider()
                Row(Modifier.padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EquipmentSymbol(isLift = true)
                    EquipmentNoticeText(notice)
                }
            }
            equipment.escalatorsTitle?.let { title ->
                if (equipment.lifts.isNotEmpty()) EquipmentDivider()
                EquipmentRow(equipment.escalators, detailsIndent = 30.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        EquipmentSymbol(isLift = false)
                        Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** Une rangée qui déplie des équipements hors service, alignés sur le texte de son titre ([detailsIndent]). */
@Composable
private fun EquipmentRow(notices: List<EquipmentNotice>, detailsIndent: Dp = 0.dp, title: @Composable () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (isOpen) 180f else 0f, label = "chevron")
    Column {
        Row(
            modifier = Modifier.fillMaxWidth()
                .clickable { isOpen = !isOpen }
                .semantics { stateDescription = if (isOpen) "Détails affichés" else "Détails masqués" }
                .padding(horizontal = 14.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(Modifier.weight(1f)) { title() }
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(isOpen) {
            Column(Modifier.padding(start = 14.dp + detailsIndent, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                notices.forEach { EquipmentNoticeText(it) }
            }
        }
    }
}

/** Un équipement hors service : ce qu'il relie, quand il revient et comment s'en passer. */
@Composable
private fun EquipmentNoticeText(notice: EquipmentNotice) {
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        notice.title?.let { Text(it, fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
        notice.place?.let { Text(it, fontSize = 15.sp) }
        notice.back?.let { EquipmentNote(it) }
        notice.advice.forEach { advice ->
            EquipmentNote(advice.label, Modifier.padding(top = 7.dp))
            Text(advice.text, fontSize = 15.sp)
        }
    }
}

@Composable
private fun EquipmentNote(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
private fun EquipmentDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/** Sur la page d'une ligne : ses stations dont un ascenseur est hors service ; en toucher une dit lequel et comment s'en passer. */
@Composable
internal fun LineLiftsSection(stations: List<StationLifts>) {
    if (stations.isEmpty()) return
    LinesSectionTitle(StationNews.LINE_TITLE)
    LinesCard {
        stations.forEachIndexed { index, station ->
            if (index > 0) EquipmentDivider()
            EquipmentRow(station.notices) {
                Column {
                    Text(station.station, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    station.note?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun EquipmentSymbol(isLift: Boolean) {
    Icon(if (isLift) Icons.Filled.Elevator else Icons.Filled.Escalator, contentDescription = null, tint = Tokens.warning, modifier = Modifier.size(20.dp))
}
