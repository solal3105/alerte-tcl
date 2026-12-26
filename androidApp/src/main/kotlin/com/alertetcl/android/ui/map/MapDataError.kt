package com.alertetcl.android.ui.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.alertetcl.android.ui.film.FilmView
import com.alertetcl.shared.models.DataOutage

/**
 * Carte posée au centre d'une carte de stationnement, des chantiers ou des Vélo'v quand Grand Lyon ne répond pas : ce qui
 * se passe, dit simplement ([DataOutage]), et « Réessayer ».
 */
@Composable
internal fun MapDataErrorCard(error: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val outage = remember(error) { DataOutage.of(error) }
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = 8.dp,
        shadowElevation = 16.dp,
        modifier = modifier.padding(20.dp).widthIn(max = 360.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilmView(outage.film)
            Text(outage.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, textAlign = TextAlign.Center)
            Text(
                outage.message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(onClick = onRetry, shape = RoundedCornerShape(10.dp)) {
                Text(DataOutage.RETRY)
            }
        }
    }
}
