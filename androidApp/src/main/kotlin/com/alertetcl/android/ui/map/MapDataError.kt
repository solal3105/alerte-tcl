package com.alertetcl.android.ui.map

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Carte posée au centre d'une carte de stationnement ou des Vélo'v quand Grand Lyon ne répond pas : ce
 * qui se passe, dit simplement (la nuit, ses serveurs sont coupés), et « Réessayer ».
 */
@Composable
internal fun MapDataErrorCard(error: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
    val isNight = hour >= 22 || hour < 6
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.97f),
        tonalElevation = 8.dp,
        shadowElevation = 16.dp,
        modifier = modifier.padding(20.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(if (isNight) "🌙" else "☁", fontSize = 44.sp)
            Text(
                if (isNight) "Les serveurs se reposent"
                else "Données temporairement indisponibles",
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                textAlign = TextAlign.Center
            )
            Text(
                if (isNight) "Grand Lyon coupe ses serveurs la nuit.\nRevenez après 6h !"
                else friendlyDataError(error),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Button(onClick = onRetry, shape = RoundedCornerShape(10.dp)) {
                Text("Réessayer")
            }
        }
    }
}

private fun friendlyDataError(err: String): String = when {
    err.contains("504") || err.contains("imeout", ignoreCase = true) ->
        "Le serveur Grand Lyon prend son temps… Réessayez dans quelques instants."
    err.contains("500") || err.contains("502") || err.contains("503") ->
        "Le serveur Grand Lyon est en maintenance. Revenez bientôt !"
    err.contains("onnection", ignoreCase = true) || err.contains("etwork", ignoreCase = true) ->
        "Vérifiez votre connexion internet."
    else -> "Une erreur inattendue s'est produite. Réessayez dans quelques instants."
}
