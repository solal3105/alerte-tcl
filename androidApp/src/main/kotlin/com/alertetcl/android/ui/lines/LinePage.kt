package com.alertetcl.android.ui.lines

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NotificationAdd
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.notifications.rememberNotificationRequest
import com.alertetcl.android.ui.components.BottomSheet
import com.alertetcl.android.ui.components.SheetHeader
import com.alertetcl.android.ui.components.PictureAndText
import com.alertetcl.android.ui.components.VehicleIllustration
import com.alertetcl.android.ui.components.openCard
import com.alertetcl.android.ui.cuts.CutLineBlock
import com.alertetcl.android.ui.live.TimetableStart
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.models.AlertDates
import com.alertetcl.shared.models.AlertSeverity
import com.alertetcl.shared.models.LineRegistry
import com.alertetcl.shared.models.LineSubscription
import com.alertetcl.shared.models.LineSubscriptions
import com.alertetcl.shared.models.LinesHub
import com.alertetcl.shared.models.NetworkCut
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.shared.models.TCLAlert
import com.alertetcl.shared.models.TrafficNews
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.util.DemoShowcase

// Page d'une ligne, ouverte de « Lignes et horaires », d'une ligne en pointillés touchée sur la carte ou
// d'une notification : comment la ligne circule maintenant, ses coupures avec leur schéma et le message de TCL,
// ses horaires par sens, ce que TCL a annoncé, et la cloche pour la suivre. Textes et décisions :
// [LinesHub] et [NetworkCuts] (module partagé). Parité iOS : LinePageView.swift.

@Composable
internal fun LinePage(
    line: String,
    news: TrafficNews,
    file: NetworkCutsFile?,
    subscriptions: Map<String, LineSubscription>,
    following: LineFollowing,
    nowEpoch: Long,
    onTimetable: (TimetableStart) -> Unit,
    onShowCut: (NetworkCut) -> Unit
) {
    val state = remember(file, news, line, nowEpoch) { LinesHub.state(file, news, line, nowEpoch) }
    val blocks = remember(file, line, nowEpoch) { NetworkCuts.lineBlocks(file, line, nowEpoch) }
    // Une alerte déjà lue comme coupure est dans son bloc, avec son message.
    val lineAlerts = remember(news, blocks, line, nowEpoch) { LinesHub.lineAlerts(news.alerts, line, blocks.map { it.cut.id }.toSet(), nowEpoch) }
    val transportLine = LineRegistry.line(line)
    // L'index peut arriver après la page, ouverte d'une notification : c'est lui qui dit que le C13 est un trolleybus.
    val summary = rememberTimetableIndex()?.line(line)
    val vehicle = VehicleModel.ofLine(line)
    val askNotifications = rememberNotificationRequest()
    val stationNews = rememberStationNews()
    val lifts = remember(stationNews, line, nowEpoch) { stationNews?.liftsOn(line, nowEpoch).orEmpty() }
    var showOptions by remember { mutableStateOf(false) }
    if (DemoShowcase.current == "alertes-options") LaunchedEffect(Unit) { kotlinx.coroutines.delay(900); showOptions = true }

    Column(
        // En haut, la place du signe, qui dépasse du badge
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // En-tête : le badge avec son signe, le nom, les terminus et la cloche.
        Row(
            modifier = Modifier.padding(start = 20.dp, end = 16.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            LineSquareBadge(line, size = 56.dp, sign = state.sign)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(state.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                summary?.let { Text(LinesHub.termini(it), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            FollowButton(
                followed = LineSubscriptions.isSubscribed(subscriptions, transportLine),
                onFollow = { following.follow(line); askNotifications() },
                onChoose = { showOptions = true },
                onUnfollow = { following.unfollow(line) }
            )
        }
        val current = blocks.firstOrNull { it.phase == NetworkCuts.Phase.NOW }
        if (current == null) {
            LineNews(
                vehicle, isDisrupted = state.isDisrupted,
                Modifier.padding(horizontal = 16.dp).openCard(RoundedCornerShape(20.dp), linesCardColor).padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LineStatusTitle(state.sign, state.status, state.isKnown)
                    Text(
                        LinesHub.calmText(state), fontSize = 16.sp,
                        color = if (state.isDisrupted) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        blocks.forEach { block ->
            // « Voir sur la carte » d'une coupure à venir qui a un tracé ; celle en cours est déjà sur la carte.
            val showOnMap = if (block.phase != NetworkCuts.Phase.NOW && NetworkCuts.previewCut(block.cut, nowEpoch) != null) {
                { onShowCut(block.cut) }
            } else null
            Box(Modifier.padding(horizontal = 16.dp)) { CutLineBlock(block, vehicle.takeIf { block === current }, onShowOnMap = showOnMap) }
        }
        lineAlerts.ongoing.forEach { TCLAlertCard(it, isUpcoming = false, nowEpoch = nowEpoch) }
        if (summary != null && summary.directions.isNotEmpty()) {
            LinesSectionTitle("Horaires")
            LinesGroup(summary.directions) { direction ->
                LinesRow(
                    onClick = { onTimetable(TimetableStart.ForDirection(summary.line, direction)) },
                    leading = { LinesRowIcon(Icons.AutoMirrored.Filled.ArrowForward) }
                ) {
                    Text("Vers ${direction.headsign}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text(LinesHub.directionNote(state, direction), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        LineLiftsSection(lifts)
        val nothingAhead = LinesHub.nothingAhead(state, blocks)
        if (lineAlerts.upcoming.isNotEmpty() || nothingAhead != null) LinesSectionTitle("À venir")
        if (lineAlerts.upcoming.isEmpty() && nothingAhead != null) {
            Text(
                nothingAhead, fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp)
            )
        }
        lineAlerts.upcoming.forEach { TCLAlertCard(it, isUpcoming = true, nowEpoch = nowEpoch) }
    }
    if (showOptions) {
        SubscriptionOptionsSheet(
            line = line,
            initial = LineSubscriptions.preferences(subscriptions, transportLine),
            onSave = { following.choose(line, it) },
            onDismiss = { showOptions = false }
        )
    }
}

/**
 * La cloche : « Suivre » ajoute la ligne à « Mes lignes » avec toutes ses notifications ; « Suivie » propose
 * de choisir les notifications ou de ne plus la suivre.
 */
@Composable
private fun FollowButton(followed: Boolean, onFollow: () -> Unit, onChoose: () -> Unit, onUnfollow: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .height(36.dp)
                .clip(RoundedCornerShape(50))
                .background(linesFillColor)
                .clickable { if (followed) menu = true else onFollow() }
                .padding(horizontal = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(if (followed) Icons.Filled.Notifications else Icons.Filled.NotificationAdd, contentDescription = null, tint = Tokens.accent, modifier = Modifier.size(18.dp))
            Text(if (followed) "Suivie" else "Suivre", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Tokens.accent)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Choisir les notifications") },
                leadingIcon = { Icon(Icons.Filled.Tune, contentDescription = null) },
                onClick = { menu = false; onChoose() }
            )
            DropdownMenuItem(
                text = { Text("Ne plus suivre", color = Tokens.error) },
                leadingIcon = { Icon(Icons.Filled.NotificationsOff, contentDescription = null, tint = Tokens.error) },
                onClick = { menu = false; onUnfollow() }
            )
        }
    }
}

// ── Briques ──────────────────────────────────────────────────────────────

/** Ce qui se passe sur une ligne et, à côté, son véhicule : content quand elle circule, embêté quand elle est perturbée. */
@Composable
internal fun LineNews(vehicle: VehicleModel, isDisrupted: Boolean, modifier: Modifier = Modifier, text: @Composable () -> Unit) {
    PictureAndText(
        modifier, isPictureLast = true,
        picture = { VehicleIllustration(vehicle, VehicleDrawing.Place.LINE_PAGE, isWorried = isDisrupted) },
        text = text
    )
}

/** Titre d'état d'une ligne ou d'une coupure : le pictogramme du signe de la coupure et le mot, en couleur, ou en gris tant qu'on n'en sait rien. */
@Composable
internal fun LineStatusTitle(sign: NetworkCuts.Sign?, title: String, isKnown: Boolean = true) {
    val icon: ImageVector = when (sign) {
        NetworkCuts.Sign.STOPPED -> Icons.Filled.RemoveCircle
        NetworkCuts.Sign.DISRUPTED -> Icons.Filled.Warning
        NetworkCuts.Sign.LATER -> Icons.Filled.Schedule
        null -> if (isKnown) Icons.Filled.CheckCircle else Icons.AutoMirrored.Filled.Help
    }
    val color = when (sign) {
        NetworkCuts.Sign.STOPPED -> Tokens.error
        null -> if (isKnown) Tokens.success else MaterialTheme.colorScheme.onSurfaceVariant
        else -> Tokens.warning
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}

/** Texte de TCL replié sur trois lignes, avec « Lire tout le message » quand il est plus long. */
@Composable
internal fun ExpandableMessage(text: String) {
    var expanded by remember(text) { mutableStateOf(false) }
    var truncated by remember(text) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text, fontSize = 14.sp,
            maxLines = if (expanded) Int.MAX_VALUE else 3,
            onTextLayout = { if (!expanded) truncated = it.hasVisualOverflow }
        )
        if (truncated && !expanded) {
            Text(
                "Lire tout le message", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Tokens.accent,
                modifier = Modifier.clickable { expanded = true }
            )
        }
    }
}

/** Une alerte de TCL qui n'a pas été lue comme coupure : en cours ou à venir, son titre, son message et jusqu'à quand. */
@Composable
private fun TCLAlertCard(alert: TCLAlert, isUpcoming: Boolean, nowEpoch: Long) {
    val accent = if (isUpcoming) MaterialTheme.colorScheme.onSurfaceVariant else Tokens.severity(alert.severity)
    LinesCard(shape = RoundedCornerShape(20.dp)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(if (isUpcoming) Icons.Filled.Event else severityIcon(alert.severity), contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                Text(if (isUpcoming) "À venir" else alert.severity.displayName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = accent)
                Spacer(Modifier.weight(1f))
                alert.debutEpoch?.let {
                    Text(AlertDates.startLabel(it, nowEpoch), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(alert.titre, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            if (alert.message.isNotBlank()) ExpandableMessage(alert.message)
            alert.finEpoch?.let {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(Icons.Filled.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(13.dp))
                    Text(AlertDates.endLabel(it, nowEpoch), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun severityIcon(severity: AlertSeverity): ImageVector = when (severity) {
    AlertSeverity.MAJOR -> Icons.Filled.Warning
    AlertSeverity.DISRUPTION -> Icons.Filled.NotificationsActive
    AlertSeverity.INFO -> Icons.Filled.Info
}

// ── Notifications d'une ligne suivie ─────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubscriptionOptionsSheet(line: String, initial: Set<AlertSeverity>, onSave: (Set<AlertSeverity>) -> Unit, onDismiss: () -> Unit) {
    var selected by remember(line) { mutableStateOf(initial) }
    BottomSheet(onDismiss = onDismiss, state = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SheetHeader(title = "Notifications", onClose = onDismiss)
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LineSquareBadge(line, size = 64.dp)
                Text(
                    "Notifications de la ligne $line", fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp)
                )
                Text(
                    "Choisissez les alertes de TCL qui vous préviennent.", fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(20.dp))
            Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                AlertSeverity.entries.forEach { severity ->
                    val isSelected = severity in selected
                    val color = Tokens.severity(severity)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(linesCardColor)
                            .clickable { selected = if (isSelected) selected - severity else selected + severity }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier.size(44.dp).clip(CircleShape).background(color.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) { Icon(severityIcon(severity), contentDescription = null, tint = color, modifier = Modifier.size(20.dp)) }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(severity.displayName, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(severity.description, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.Circle, contentDescription = null,
                            tint = if (isSelected) color else MaterialTheme.colorScheme.outline, modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { onSave(selected); onDismiss() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                colors = if (selected.isEmpty()) ButtonDefaults.buttonColors(containerColor = Tokens.error) else ButtonDefaults.buttonColors()
            ) {
                Text(if (selected.isEmpty()) "Ne plus suivre" else "Enregistrer", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(vertical = 4.dp))
            }
            TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Text("Annuler")
            }
        }
    }
}
