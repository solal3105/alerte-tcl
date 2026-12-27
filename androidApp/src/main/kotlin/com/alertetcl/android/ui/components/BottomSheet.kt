package com.alertetcl.android.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Une feuille posée sur l'écran. Déployée, elle s'arrête sous la barre d'état ; laissée à Material, la hauteur de cette barre
 * resterait vide au-dessus de la poignée, même à mi-hauteur.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(
    onDismiss: () -> Unit,
    state: SheetState = rememberModalBottomSheetState(),
    dragHandle: @Composable (() -> Unit)? = { SheetHandle() },
    content: @Composable ColumnScope.() -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.statusBarsPadding(),
        sheetState = state,
        dragHandle = dragHandle,
        contentWindowInsets = { WindowInsets.navigationBars }
    ) {
        DeployWithKeyboard(state)
        content()
    }
}

/** La poignée d'une feuille, sans les marges que Material lui donne : le titre commence juste dessous. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SheetHandle(modifier: Modifier = Modifier) {
    BottomSheetDefaults.DragHandle(modifier.height(26.dp).wrapContentHeight(unbounded = true))
}

/** Le texte de la fiche d'un véhicule et de celle d'un arrêt : des lignes serrées et des lettres jointes, au lieu des écarts d'un long texte. */
@Composable
fun SheetText(content: @Composable () -> Unit) {
    ProvideTextStyle(TextStyle(lineHeight = 1.3.em, letterSpacing = 0.sp), content)
}

/** Quand le clavier bouge, Material remet la feuille au milieu de la place qui reste et la suite passerait derrière lui : elle se redéploie. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DeployWithKeyboard(sheet: SheetState) {
    val keyboard = WindowInsets.ime
    val density = LocalDensity.current
    LaunchedEffect(sheet) {
        snapshotFlow { keyboard.getBottom(density) }.drop(1).collect { if (sheet.targetValue == SheetValue.PartiallyExpanded) launch { sheet.expand() } }
    }
}
