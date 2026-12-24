package com.alertetcl.android.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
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
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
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
