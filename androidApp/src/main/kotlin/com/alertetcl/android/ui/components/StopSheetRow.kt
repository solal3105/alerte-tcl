package com.alertetcl.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

private val MARK_WIDTH = 44.dp
private val MARK_GAP = 12.dp

/** Avec un très grand texte, le signe d'une rangée passe au-dessus et laisse toute la largeur. */
private val isStacked: Boolean @Composable get() = LocalDensity.current.fontScale >= 1.5f

/**
 * Une rangée de la fiche d'un arrêt : son signe [mark] (badge de ligne ou pictogramme) dans une colonne de même largeur partout, et tous les
 * textes partent du même bord. Sans signe, elle est la suite de la rangée du dessus : rien ne l'en écarte et la colonne reste vide.
 */
@Composable
internal fun StopSheetRow(modifier: Modifier = Modifier, mark: (@Composable () -> Unit)? = null, content: @Composable () -> Unit) {
    val row = modifier.fillMaxWidth().padding(start = 16.dp, top = if (mark == null) 0.dp else 12.dp, end = 16.dp, bottom = 12.dp)
    if (isStacked) {
        Column(row, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            mark?.invoke()
            content()
        }
    } else {
        Row(row, horizontalArrangement = Arrangement.spacedBy(MARK_GAP)) {
            Box(Modifier.width(MARK_WIDTH), contentAlignment = Alignment.TopCenter) { mark?.invoke() }
            Box(Modifier.weight(1f)) { content() }
        }
    }
}

/** Le trait entre deux rangées, qui part du bord des textes. */
@Composable
internal fun StopSheetDivider() {
    HorizontalDivider(
        Modifier.padding(start = if (isStacked) 16.dp else 16.dp + MARK_WIDTH + MARK_GAP), color = MaterialTheme.colorScheme.outlineVariant
    )
}
