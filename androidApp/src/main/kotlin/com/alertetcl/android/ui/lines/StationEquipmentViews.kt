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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.components.WhileShown
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.models.EquipmentNotice
import com.alertetcl.shared.models.StationLifts
import com.alertetcl.shared.models.StationNews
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

/** En haut de la fiche d'un arrêt : combien d'équipements y sont hors service ; la toucher dit lesquels. */
@Composable
internal fun StopEquipmentCard(title: String, notices: List<EquipmentNotice>) {
    var isOpen by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (isOpen) 180f else 0f, label = "chevron")
    Surface(shape = MaterialTheme.shapes.large, color = linesCardColor, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable { isOpen = !isOpen }
                    .semantics { stateDescription = if (isOpen) "Détails affichés" else "Détails masqués" }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                EquipmentSymbol(isLift = notices.any { it.isLift })
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.outline, modifier = Modifier.rotate(turn))
            }
            AnimatedVisibility(isOpen) {
                Column(Modifier.padding(horizontal = 14.dp)) {
                    notices.forEach { notice ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        EquipmentNoticeText(notice, Modifier.padding(vertical = 13.dp))
                    }
                }
            }
        }
    }
}

/** Un équipement hors service : ce qu'il relie, quand il revient et le conseil de TCL pour s'en passer. */
@Composable
private fun EquipmentNoticeText(notice: EquipmentNotice, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(notice.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        notice.place?.let { Text(it, fontSize = 15.sp) }
        notice.back?.let { Text(it, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        notice.advice?.let { Text(it, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp)) }
    }
}

/** Sur la page d'une ligne : ses stations dont un ascenseur est hors service. */
@Composable
internal fun LineLiftsSection(stations: List<StationLifts>) {
    if (stations.isEmpty()) return
    LinesSectionTitle(StationNews.LINE_TITLE)
    stations.forEach { station ->
        LinesCard(shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    EquipmentSymbol(isLift = true)
                    Text(station.station, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                }
                station.notices.forEachIndexed { index, notice ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    EquipmentNoticeText(notice)
                }
            }
        }
    }
}

@Composable
private fun EquipmentSymbol(isLift: Boolean) {
    Icon(if (isLift) Icons.Filled.Elevator else Icons.Filled.Escalator, contentDescription = null, tint = Tokens.warning, modifier = Modifier.size(24.dp))
}
