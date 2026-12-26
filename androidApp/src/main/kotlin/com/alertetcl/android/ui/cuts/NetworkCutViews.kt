package com.alertetcl.android.ui.cuts

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.colorFromHex
import com.alertetcl.android.ui.components.LineBadge
import com.alertetcl.android.ui.components.openCard
import com.alertetcl.android.ui.lines.ExpandableMessage
import com.alertetcl.android.ui.lines.LineNews
import com.alertetcl.android.ui.lines.LineSignRow
import com.alertetcl.android.ui.lines.LineStatusTitle
import com.alertetcl.android.ui.lines.LinesGroup
import com.alertetcl.android.ui.lines.linesCardColor
import com.alertetcl.android.ui.lines.linesFillColor
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.models.LineColors
import com.alertetcl.shared.models.NetworkCut
import com.alertetcl.shared.models.NetworkCuts

// Coupures du réseau : briques des fiches d'arrêt, de la page d'une ligne et de la feuille d'un repère.
// Tout ce qui est écrit ou décidé vient de [NetworkCuts] (module partagé) ; ces vues ne font que dessiner. Règles dans DESIGN.md
// (« Coupures du réseau »). La carte est dans `ui/live/NetworkCutsMapLayer.kt`.

/** Phrase d'une carte de passages quand la ligne ne passe pas ici, maintenant ou ce soir. */
@Composable
internal fun CutNoticeRow(stopCut: NetworkCuts.StopCut, nowEpoch: Long) {
    val now = stopCut.timing.phase == NetworkCuts.Phase.NOW
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            if (now) Icons.Filled.RemoveCircle else Icons.Filled.Schedule, null,
            tint = if (now) Tokens.error else Tokens.warning, modifier = Modifier.size(18.dp).padding(top = 1.dp)
        )
        Text(NetworkCuts.stopNotice(stopCut, nowEpoch), fontSize = 14.sp)
    }
}

// ── Fiche de ligne ───────────────────────────────────────────────────────

/**
 * Bloc d'une coupure sur la page d'une ligne : son état, ce qui ne circule pas et quand, où sur un petit
 * schéma, et le message de TCL.
 *
 * @param hasVehicle le véhicule de la ligne est à côté : la première des coupures en cours.
 */
@Composable
internal fun CutLineBlock(block: NetworkCuts.LineBlock, hasVehicle: Boolean, onShowOnMap: (() -> Unit)?) {
    Column(
        modifier = Modifier.openCard(RoundedCornerShape(20.dp), linesCardColor).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (hasVehicle) LineNews(block.cut.ligne, isDisrupted = true) { CutNews(block) } else CutNews(block)
        block.note?.let { note ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Filled.Warning, null, tint = Tokens.warning, modifier = Modifier.size(14.dp).padding(top = 2.dp))
                Text(note, fontSize = 13.sp, color = Tokens.warning)
            }
        }
        if (block.diagram.isNotEmpty()) {
            Box(Modifier.padding(top = 8.dp)) { CutDiagram(block.diagram, block.cut.ligne, block.phase == NetworkCuts.Phase.NOW) }
        }
        if (block.cut.message.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(linesFillColor).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Message de TCL", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ExpandableMessage(block.cut.message)
            }
        }
        if (onShowOnMap != null) {
            FilledTonalButton(onClick = onShowOnMap, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)) {
                Icon(Icons.Filled.Map, null, modifier = Modifier.size(18.dp))
                Text("Voir sur la carte", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

/** L'état de la ligne, ce qui ne circule pas et jusqu'à quand. */
@Composable
private fun CutNews(block: NetworkCuts.LineBlock) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        LineStatusTitle(block.sign, block.status ?: "Coupure annoncée")
        Text(block.headline, fontSize = 16.sp)
        block.detail?.let { Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

/**
 * Schéma de la ligne : arrêts desservis en anneaux à la couleur de la ligne, tronçon coupé en
 * pointillé gris et arrêts barrés quand c'est maintenant, en tirets à sa couleur quand c'est à venir.
 */
@Composable
private fun CutDiagram(stops: List<NetworkCuts.DiagramStop>, line: String, isNow: Boolean) {
    val lineColor = colorFromHex(LineColors.backgroundHex(line))
    val cutColor = Tokens.cutTrace
    val ring = linesCardColor
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth().height(64.dp)) {
        val width = constraints.maxWidth.toFloat()
        val inset = with(density) { 12.dp.toPx() }
        val step = if (stops.size > 1) (width - 2 * inset) / (stops.size - 1) else 0f
        val xs = stops.indices.map { if (stops.size > 1) inset + it * step else width / 2 }
        val rowY = with(density) { 10.dp.toPx() }
        Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            val gap = 18.dp.toPx()
            stops.dropLast(1).forEachIndexed { i, stop ->
                val a = xs[i]; val b = xs[i + 1]; val mid = (a + b) / 2
                val color = if (stop.cutAfter && isNow) cutColor else lineColor
                val (strokeWidth, effect, cap) = when {
                    !stop.cutAfter -> Triple(4.dp.toPx(), null, StrokeCap.Round)
                    isNow -> Triple(3.dp.toPx(), PathEffect.dashPathEffect(floatArrayOf(0.1f, 7.dp.toPx())), StrokeCap.Round)
                    else -> Triple(4.dp.toPx(), PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 5.dp.toPx())), StrokeCap.Butt)
                }
                val half = if (stop.gapAfter) gap / 2 else 0f
                drawLine(color, Offset(a, rowY), Offset(mid - half, rowY), strokeWidth, cap, effect)
                drawLine(color, Offset(mid + half, rowY), Offset(b, rowY), strokeWidth, cap, effect)
            }
            stops.forEachIndexed { i, stop ->
                val center = Offset(xs[i], rowY)
                if (stop.cut && isNow) {
                    val r = 7.dp.toPx()
                    drawCircle(ring, r, center)
                    drawCircle(cutColor, r, center, style = Stroke(1.6.dp.toPx()))
                    val d = r * 0.45f
                    drawLine(cutColor, center + Offset(-d, -d), center + Offset(d, d), 1.6.dp.toPx(), StrokeCap.Round)
                    drawLine(cutColor, center + Offset(d, -d), center + Offset(-d, d), 1.6.dp.toPx(), StrokeCap.Round)
                } else {
                    val r = (if (stop.bound) 9.dp else 6.5.dp).toPx()
                    drawCircle(ring, r, center)
                    drawCircle(lineColor, r - 1.5.dp.toPx(), center, style = Stroke(3.dp.toPx()))
                }
            }
        }
        val labelWidth = width / stops.size
        stops.forEachIndexed { i, stop ->
            if (stop.gapAfter && i < stops.lastIndex) {
                val mid = (xs[i] + xs[i + 1]) / 2
                Text("…", fontSize = 12.sp, color = muted, modifier = Modifier.offset(x = with(density) { mid.toDp() - 4.dp }, y = (-2).dp))
            }
            val x = (xs[i] - labelWidth / 2).coerceIn(0f, width - labelWidth)
            Text(
                stop.name, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                fontWeight = if (stop.bound) FontWeight.SemiBold else FontWeight.Normal,
                color = if (stop.cut && isNow) muted else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.width(with(density) { labelWidth.toDp() }).offset(x = with(density) { x.toDp() }, y = 24.dp)
            )
        }
    }
}

// ── Carte ────────────────────────────────────────────────────────────────

/**
 * Page d'un repère où passent plusieurs lignes coupées, dans une feuille de lignes : la cause commune quand
 * il y en a une, puis chaque ligne, ce qui ne roule pas et jusqu'à quand. Touchez une ligne pour sa page.
 */
@Composable
internal fun CutMarkerPage(marker: NetworkCuts.CutMarker, nowEpoch: Long, onLine: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        NetworkCuts.markerCause(marker)?.let {
            Text(it, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp))
        }
        LinesGroup(NetworkCuts.markerRows(marker, nowEpoch), modifier = Modifier.padding(top = 10.dp)) { row ->
            LineSignRow(row.cut.ligne, row.sign, row.title, row.text, onClick = { onLine(row.cut.ligne) })
        }
    }
}

/** Bandeau de l'aperçu d'une coupure annoncée : quand elle aura lieu, et le retour à la carte en direct. */
@Composable
internal fun CutPreviewBanner(cut: NetworkCut, title: String, onClose: () -> Unit) {
    Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 4.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LineBadge(cut.ligne, size = 28.dp, fontSize = 11.sp)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("Coupure annoncée par TCL, sans les véhicules", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onClose) { Text("Revenir au direct", fontSize = 12.sp) }
        }
    }
}
