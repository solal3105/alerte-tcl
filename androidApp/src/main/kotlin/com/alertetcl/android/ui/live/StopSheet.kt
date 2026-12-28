package com.alertetcl.android.ui.live

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.automirrored.filled.Accessible
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.components.LineBadge
import com.alertetcl.android.ui.components.SheetHeader
import com.alertetcl.android.ui.components.WhileShown
import com.alertetcl.android.ui.components.rememberNow
import com.alertetcl.android.ui.lines.StopEquipmentCard
import com.alertetcl.android.ui.lines.StopLiftAlert
import com.alertetcl.android.ui.lines.rememberFollowedLines
import com.alertetcl.android.ui.lines.rememberStationNews
import com.alertetcl.android.ui.lines.rememberSubscriptions
import com.alertetcl.shared.models.MergedStop
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.shared.models.StopLineFocus
import com.alertetcl.shared.models.StopNotice
import com.alertetcl.shared.models.StopSheet
import com.alertetcl.shared.models.StopSheetAnswers
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.network.PhoneNetwork
import com.alertetcl.shared.services.LineTermini
import com.alertetcl.shared.services.TimetableService
import com.alertetcl.shared.services.TransitStopService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * La fiche d'un arrêt touché sur la carte : une carte par ligne, celles qu'on suit d'abord, avec le prochain passage dans chaque sens et le
 * véhicule qui vient (parité iOS StopSheet).
 */
@Composable
internal fun StopSheet(
    stop: MergedStop,
    /** Positions des véhicules, pour « où est mon bus ». */
    vehicles: List<Vehicle>,
    /** Coupures du réseau : les horaires prévus pendant une coupure sont retirés et la carte de la ligne le dit. */
    networkCuts: NetworkCutsFile?,
    /** Ouvre tous les horaires d'un sens à cet arrêt. */
    onTimetable: (TimetableStart.ForStop) -> Unit,
    /** Cadre la carte sur un véhicule en approche et l'arrêt. */
    onLocateVehicle: (Vehicle) -> Unit,
    /** Déploie la feuille : à mi-hauteur, ce qui suit les passages est sous le bord de l'écran. */
    expand: suspend () -> Unit,
    onClose: () -> Unit
) {
    // Tout ce qui répond à la fiche, et ce qu'il faut en montrer (module partagé). Les réponses arrivent souvent au même instant : la
    // fiche se refait une fois pour toutes celles d'une même image.
    val answers = remember(stop.id) { StopSheetAnswers(stop.nom, stop.stops.associate { it.id to it.desserte }) }
    var received by remember(answers) { mutableIntStateOf(0) }
    val sheet = remember(answers, received) { answers.sheet() }
    LaunchedEffect(answers, vehicles) {
        answers.vehiclesMoved(vehicles)
        received++
    }
    // Toutes les 30 s tant que la fiche est ouverte, et tout de suite avec « Réessayer ». Chaque quai s'affiche dès qu'il répond : l'attente
    // perçue est celle du plus rapide, pas du plus lent. Les bouts de ligne sont gardés d'une fois sur l'autre : les redemander ne coûte
    // rien, et ils reviennent avec le réseau.
    var retries by remember(answers) { mutableIntStateOf(0) }
    WhileShown(answers, retries) {
        while (true) {
            answers.startRefresh()
            coroutineScope {
                launch {
                    answers.terminiAnswered(LineTermini.all())
                    received++
                }
                for (quay in stop.stops) launch {
                    val passages = try {
                        TransitStopService.shared.fetchPassagesForStop(quay.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                    answers.quayAnswered(quay.id, passages)
                    received++
                }
            }
            delay(PhoneNetwork.pauseMs(30_000))
        }
    }
    // Une lecture va au bout même si un quai répond entre-temps : seule la fermeture de la fiche l'interrompt.
    val scope = rememberCoroutineScope()
    val stopIds = remember(stop.id) { stop.stops.map { it.id } }
    LaunchedEffect(answers, received) {
        for (group in answers.timetablesToAsk()) scope.launch {
            try {
                val timetable = TimetableService.shared.findForStop(group.line, group.directionCode, group.terminus, stopIds, stop.nom)
                answers.timetableAnswered(group.key, timetable)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                answers.timetableFailed(group.key)
            }
            received++
        }
    }
    // L'état de chaque passage se recalcule chaque seconde : aucun délai ne reste figé entre deux rafraîchissements.
    val nowMs by rememberNow(1_000)
    val minute by remember { derivedStateOf { nowMs / 60_000 } }
    val stopCuts = remember(networkCuts, minute) {
        NetworkCuts.stopCuts(networkCuts, stop.nom, stop.coordinate, stop.allLines, minute * 60)
    }
    val stationNews = rememberStationNews()
    val equipment = remember(stationNews, stop, minute) { stationNews?.atStop(stop, minute * 60) }
    val followed = rememberFollowedLines(rememberSubscriptions())
    val lines = remember(sheet, followed) { sheet.lines(followed) }
    val list = rememberLazyListState()

    Column {
        SheetHeader(
            title = stop.nom,
            onClose = onClose,
            subtitle = stop.commune.ifEmpty { null },
            note = if (stop.pmr && equipment?.alert == null) {
                { Icon(Icons.AutoMirrored.Filled.Accessible, "Accessible en fauteuil roulant", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(15.dp)) }
            } else null
        )
        equipment?.alert?.let { alert ->
            // La carte des équipements suit celles des lignes ou, quand il n'y en a pas, ce qui le dit
            StopLiftAlert(alert, onShowDetails = {
                scope.launch {
                    expand()
                    list.animateScrollToItem(lines.size + if (sheet.notice == null) 0 else 1)
                }
            })
        }
        if (lines.size >= StopSheet.LINES_WITH_SHORTCUTS) {
            LineShortcuts(lines.map { it.line }, onSelect = { index -> scope.launch { list.animateScrollToItem(index) } })
        }
        // Seules les cartes à l'écran existent et suivent l'heure : un grand pôle en compte une vingtaine.
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            sheet.notice?.let { notice ->
                item {
                    StopSheetNotice(notice, onRetry = {
                        answers.retry()
                        received++
                        retries++
                    })
                }
            }
            items(lines, key = { it.line }) { line ->
                LineBoardCard(
                    line, stopCuts, nowMs,
                    onShowTimetable = { row ->
                        val focus = row.group.run { StopLineFocus(this.line, directionCode, terminus, stop.nom, stop.latitude, stop.longitude) }
                        onTimetable(TimetableStart.ForStop(focus, stopIds))
                    },
                    onLocate = { vehicle -> vehicles.firstOrNull { it.id == vehicle.id }?.let(onLocateVehicle) }
                )
            }
            equipment?.takeIf { it.isAnythingOut }?.let { item(key = "équipements") { StopEquipmentCard(it) } }
            equipment?.allClear?.takeIf { sheet.notice == null }?.let { text ->
                item {
                    Text(
                        text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                    )
                }
            }
        }
    }
}

/** Les lignes de l'arrêt : toucher un badge mène à sa carte. */
@Composable
private fun LineShortcuts(lines: List<String>, onSelect: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 13.dp), modifier = Modifier.fillMaxWidth()) {
        itemsIndexed(lines, key = { _, line -> line }) { index, line ->
            Box(
                Modifier.clickable { onSelect(index) }.padding(horizontal = 3.dp, vertical = 8.dp)
                    .clearAndSetSemantics { contentDescription = NetworkCuts.lineName(line) }
            ) { LineBadge(line, size = 28.dp) }
        }
    }
}

/** Ce qui tient lieu de passages au milieu de la fiche : l'attente, ou la raison pour laquelle il n'y a rien à montrer. */
@Composable
private fun StopSheetNotice(notice: StopNotice, onRetry: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when (notice) {
            StopNotice.LOADING -> CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
            StopNotice.FAILED -> Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(36.dp))
            StopNotice.ARRIVAL_ONLY -> Icon(Icons.AutoMirrored.Filled.DirectionsWalk, null, tint = color, modifier = Modifier.size(36.dp))
            StopNotice.NONE_ANNOUNCED -> Icon(Icons.Filled.AccessTime, null, tint = color, modifier = Modifier.size(36.dp))
        }
        Text(notice.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = color)
        notice.detail?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = color, textAlign = TextAlign.Center) }
        if (notice == StopNotice.FAILED) TextButton(onClick = onRetry) { Text("Réessayer") }
    }
}
