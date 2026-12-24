package com.alertetcl.android.ui.intro

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.lines.LineSquareBadge
import com.alertetcl.android.ui.lines.linesFillColor
import com.alertetcl.android.ui.theme.Tokens
import com.alertetcl.shared.models.DataOutage
import com.alertetcl.shared.models.Intro
import com.alertetcl.shared.models.IntroStep
import com.alertetcl.shared.models.LinesHub
import com.alertetcl.shared.models.TimetableIndex

/** La carte du bas à une étape de l'accueil : son contenu, puis ses boutons. */
@Composable
internal fun IntroCard(step: IntroStep, followsLines: Boolean, onMain: () -> Unit, onSkip: () -> Unit, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 16.dp).wrapContentWidth().widthIn(max = 520.dp)
    ) {
        content()
        Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            step.main(followsLines)?.let { IntroButton(it, isMain = true, onMain) }
            step.skip(followsLines)?.let { IntroButton(it, isMain = false, onSkip) }
        }
    }
}

@Composable
internal fun IntroText(step: IntroStep, modifier: Modifier = Modifier) {
    Column(modifier.padding(top = 28.dp, bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(step.title, Modifier.semantics { heading() }, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
        Text(step.body, fontSize = 17.sp, lineHeight = 24.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun IntroButton(title: String, isMain: Boolean, onClick: () -> Unit) {
    Button(
        onClick, Modifier.fillMaxWidth().heightIn(min = 54.dp), shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = if (isMain) Tokens.accent else linesFillColor, contentColor = if (isMain) Color.White else Tokens.accent)
    ) { Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
}

/**
 * Le texte de l'étape des lignes, puis toutes les lignes du réseau, à toucher pour les suivre : tout défile ensemble.
 *
 * @param network nul tant que la liste n'est pas là ; [hasFailed] si elle n'a pas pu être lue.
 */
@Composable
internal fun IntroLines(network: TimetableIndex?, hasFailed: Boolean, isFollowed: (String) -> Boolean, onToggle: (String, Boolean) -> Unit, onRetry: () -> Unit, modifier: Modifier) {
    val sections = remember(network) { network?.let(LinesHub::sections).orEmpty() }
    LazyVerticalGrid(
        GridCells.Adaptive(minSize = 52.dp), modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween, verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { IntroText(IntroStep.LINES) }
        if (network == null) item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (hasFailed) {
                    Text(Intro.LINES_UNAVAILABLE, fontSize = 16.sp, textAlign = TextAlign.Center)
                    TextButton(onRetry) { Text(DataOutage.RETRY, fontSize = 16.sp, fontWeight = FontWeight.SemiBold) }
                } else CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
            }
        }
        sections.forEach { section ->
            item(key = section.title, span = { GridItemSpan(maxLineSpan) }, contentType = "titre") {
                Text(
                    section.title, Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() },
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(section.lines, key = { it }, contentType = { "ligne" }) { line -> LineTile(line, isFollowed(line)) { onToggle(line, it) } }
        }
    }
}

/** Le badge d'une ligne, cerclé et coché quand elle est suivie. */
@Composable
private fun LineTile(line: String, isFollowed: Boolean, onToggle: (Boolean) -> Unit) {
    val chosen by animateFloatAsState(if (isFollowed) 1f else 0f, label = "choisie")
    val accent = Tokens.accent
    Box(
        Modifier.toggleable(isFollowed, role = Role.Checkbox, onValueChange = onToggle).heightIn(min = 52.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.border(2.5.dp, accent.copy(alpha = chosen), RoundedCornerShape(13.dp)).padding(4.dp)) { LineSquareBadge(line, size = 44.dp) }
        Icon(
            Icons.Filled.Check, contentDescription = null, tint = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = 5.dp, y = (-5).dp).scale(chosen).size(20.dp).background(accent, CircleShape).padding(3.dp)
        )
    }
}
