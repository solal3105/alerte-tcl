package com.alertetcl.android.ui.lines

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.data.FavoritesStore
import com.alertetcl.android.ui.components.LineBadge
import com.alertetcl.android.ui.components.glass
import com.alertetcl.android.ui.live.cutSignBitmap
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.design.MapStyle
import com.alertetcl.shared.models.AlertSeverity
import com.alertetcl.shared.models.LineRegistry
import com.alertetcl.shared.models.LineSubscription
import com.alertetcl.shared.models.LineSubscriptions
import com.alertetcl.shared.models.LinesHub
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.shared.models.TCLAlert
import com.alertetcl.shared.util.DemoShowcase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// Briques de « Lignes et horaires » : badge de ligne avec son signe, capsule de la carte, rangées et
// blocs des listes, lignes suivies. Parité iOS : LinesHubViews.swift.

/** Fond des blocs d'une feuille de lignes (rangées groupées, cartes), un ton au-dessus de la feuille. */
internal val linesCardColor: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHigh

/** Fond neutre posé sur un bloc : pictogrammes des rangées, message de TCL. */
internal val linesFillColor: Color
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme.surfaceContainerHighest

// ── Lignes suivies ───────────────────────────────────────────────────────

/** Abonnements enregistrés (la cloche de chaque ligne) ; simulés et jamais enregistrés en démo. */
@Composable
internal fun rememberSubscriptions(): Map<String, LineSubscription> {
    val context = LocalContext.current
    val store = remember { FavoritesStore(context) }
    val stored by store.lineSubscriptions.collectAsState(initial = emptyMap())
    return if (DemoShowcase.isAlertsCase) DemoShowcase.subscriptions() else stored
}

/** Les lignes suivies, sous leur nom affiché, d'après les lignes du réseau connues de l'index. */
@Composable
internal fun rememberFollowedLines(subscriptions: Map<String, LineSubscription>): List<String> {
    val lines by LineRegistry.lines.collectAsState()
    return remember(subscriptions, lines) { LinesHub.followed(subscriptions, lines) }
}

/** La cloche d'une ligne : la suivre avec toutes ses notifications, choisir lesquelles, ne plus la suivre. */
internal class LineFollowing(private val store: FavoritesStore, private val scope: CoroutineScope) {
    fun follow(line: String) = update { LineSubscriptions.subscribe(it, LineRegistry.line(line)) }

    /** Aucune notification choisie revient à ne plus suivre la ligne. */
    fun choose(line: String, severities: Set<AlertSeverity>) = update { LineSubscriptions.subscribe(it, LineRegistry.line(line), severities) }

    fun unfollow(line: String) = update { LineSubscriptions.unsubscribe(it, LineRegistry.line(line)) }

    private fun update(transform: (Map<String, LineSubscription>) -> Map<String, LineSubscription>) {
        scope.launch { store.updateLineSubscriptions(transform) }
    }
}

@Composable
internal fun rememberLineFollowing(): LineFollowing {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember { LineFollowing(FavoritesStore(context), scope) }
}

// ── Badge de ligne avec son signe ────────────────────────────────────────

/**
 * Badge d'une ligne dans les listes, avec le signe de sa coupure en haut à droite quand la ligne
 * est touchée. Le numéro suit la taille du texte du téléphone et n'est jamais coupé ([LineBadge]).
 */
@Composable
internal fun LineSquareBadge(line: String, size: Dp, sign: NetworkCuts.Sign? = null) {
    Box(modifier = Modifier.clearAndSetSemantics { contentDescription = NetworkCuts.lineName(line) }) {
        LineBadge(line, size = size)
        if (sign != null) {
            val isDark = isSystemInDarkTheme()
            // Le signe et son liseré : le diamètre suit la taille du badge, comme sur iOS.
            val diameter = MapStyle.cutSignDiameter(size.value.toDouble()).toFloat()
            val bitmap = remember(sign, isDark, diameter) { cutSignBitmap(sign, isDark, diameter).asImageBitmap() }
            val outer = (diameter + 2 * MapStyle.CUT_SIGN_RING.toFloat()).dp
            Image(
                bitmap, contentDescription = null,
                modifier = Modifier.size(outer).align(Alignment.TopEnd).offset(x = outer * 0.45f, y = -outer * 0.45f)
            )
        }
    }
}

// ── Capsule de la carte ──────────────────────────────────────────────────

/**
 * Entrée de « Lignes et horaires » en bas à gauche de la carte : le titre, puis jusqu'à trois lignes
 * suivies touchées avec leur signe, et « +N » pour les autres. Le titre s'efface quand la place manque.
 */
@Composable
fun LinesCapsule(alerts: List<TCLAlert>, file: NetworkCutsFile?, nowEpoch: Long, onClick: () -> Unit) {
    val followed = rememberFollowedLines(rememberSubscriptions())
    val capsule = remember(alerts, file, followed, nowEpoch) { LinesHub.capsule(LinesHub.myLines(file, alerts, followed, nowEpoch)) }
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .height(50.dp)
            .glass(shape)
            .clickable(onClick = onClick)
            .clearAndSetSemantics { contentDescription = "Lignes et horaires" },
        contentAlignment = Alignment.CenterStart
    ) {
        FirstThatFits(
            { CapsuleContent(capsule, withTitle = true) },
            { CapsuleContent(capsule, withTitle = false) }
        )
    }
}

@Composable
private fun CapsuleContent(capsule: LinesHub.Capsule, withTitle: Boolean) {
    Row(
        modifier = Modifier.fillMaxHeight().padding(start = 15.dp, end = if (capsule.badges.isEmpty()) 18.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, tint = Tokens.accent, modifier = Modifier.size(22.dp))
        if (withTitle) Text("Lignes et horaires", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
        capsule.badges.forEach { badge ->
            Box(Modifier.padding(end = 4.dp)) { LineSquareBadge(badge.line, size = 26.dp, sign = badge.sign) }
        }
        if (capsule.more > 0) Text("+${capsule.more}", fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

/** Le premier contenu qui tient dans la largeur offerte, sinon le dernier (comme `ViewThatFits` sur iOS). */
@Composable
private fun FirstThatFits(vararg variants: @Composable () -> Unit) {
    SubcomposeLayout { constraints ->
        val free = Constraints(maxHeight = constraints.maxHeight)
        var placeables = emptyList<Placeable>()
        for ((index, variant) in variants.withIndex()) {
            placeables = subcompose(index, variant).map { it.measure(free) }
            if ((placeables.maxOfOrNull { it.width } ?: 0) <= constraints.maxWidth) break
        }
        val width = (placeables.maxOfOrNull { it.width } ?: 0).coerceAtMost(constraints.maxWidth)
        layout(width, placeables.maxOfOrNull { it.height } ?: 0) { placeables.forEach { it.placeRelative(0, 0) } }
    }
}

// ── Listes ───────────────────────────────────────────────────────────────

/** Titre d'une partie de la feuille, avec un bouton à droite (« Modifier »). */
@Composable
internal fun LinesSectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Bloc arrondi des listes et des cartes, posé sur la feuille. */
@Composable
internal fun LinesCard(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(16.dp), content: @Composable ColumnScope.() -> Unit) {
    Surface(shape = shape, color = linesCardColor, modifier = modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
        Column(content = content)
    }
}

/** Rangées séparées par un filet, dans un même bloc arrondi. */
@Composable
internal fun <T> LinesGroup(items: List<T>, modifier: Modifier = Modifier, row: @Composable (T) -> Unit) {
    LinesCard(modifier) {
        items.forEachIndexed { index, item ->
            if (index > 0) HorizontalDivider(modifier = Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)
            row(item)
        }
    }
}

/** Rangée d'une liste groupée : un visuel à gauche, un texte, et un chevron quand elle ouvre une page. */
@Composable
internal fun LinesRow(
    onClick: (() -> Unit)?,
    leading: @Composable () -> Unit,
    startPadding: Dp = 16.dp,
    text: @Composable ColumnScope.() -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(start = startPadding, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        leading()
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp), content = text)
        if (onClick != null) Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.outline)
    }
}

/**
 * Une ligne dans une liste : son badge avec son signe, son nom et une phrase (comment elle circule, ou ses
 * terminus). Dans « Mes lignes » et la recherche.
 */
@Composable
internal fun LineSignRow(line: String, sign: NetworkCuts.Sign?, title: String, text: String, startPadding: Dp = 16.dp, onClick: (() -> Unit)?) {
    LinesRow(onClick = onClick, leading = { LineSquareBadge(line, size = 36.dp, sign = sign) }, startPadding = startPadding) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        Text(text, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Pictogramme d'une rangée sans badge de ligne, sur un fond neutre. */
@Composable
internal fun LinesRowIcon(icon: ImageVector, shape: Shape = RoundedCornerShape(9.dp), tint: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Box(
        modifier = Modifier.size(36.dp).clip(shape).background(linesFillColor),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
    }
}
