package com.alertetcl.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Verre dépoli des surfaces flottantes (tuiles, capsules, boutons de carte) : fond translucide,
 * liseré clair qui accroche la lumière en haut à gauche. Assez couvrant par défaut pour qu'un texte
 * posé dessus se lise sur une carte chargée, en clair comme en sombre (le même voile que sur iOS : plus
 * léger, le thème sombre restait à moitié clair sur un fond de carte clair). En sombre, le liseré est
 * atténué : blanc franc, il éclairait chaque surface d'un cadre.
 */
@Composable
fun Modifier.glass(shape: Shape, alpha: Float = 0.82f): Modifier {
    val surface = MaterialTheme.colorScheme.surface
    val rim = if (surface.luminance() < 0.5f) listOf(0.24f, 0.05f) else listOf(0.75f, 0.15f)
    return this
        .clip(shape)
        .background(surface.copy(alpha = alpha))
        .border(1.dp, Brush.linearGradient(rim.map { Color.White.copy(alpha = it) }), shape)
}
