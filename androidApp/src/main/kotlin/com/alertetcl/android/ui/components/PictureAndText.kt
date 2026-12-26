package com.alertetcl.android.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Une image et, à côté, ce qui se lit. Avec un très grand texte, l'image passe au-dessus et lui laisse toute la largeur
 * (parité iOS PictureAndText).
 *
 * @param isPictureLast l'image est à droite du texte.
 */
@Composable
fun PictureAndText(modifier: Modifier = Modifier, isPictureLast: Boolean = false, picture: @Composable () -> Unit, text: @Composable () -> Unit) {
    if (LocalDensity.current.fontScale >= 1.5f) {
        Column(modifier, Arrangement.spacedBy(14.dp)) {
            picture()
            text()
        }
    } else {
        Row(modifier, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            if (!isPictureLast) picture()
            Box(Modifier.weight(1f)) { text() }
            if (isPictureLast) picture()
        }
    }
}
