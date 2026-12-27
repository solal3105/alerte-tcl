package com.alertetcl.android.notifications

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * Demande au téléphone le droit d'envoyer des notifications, au moment où l'on suit une ligne, puis fait [then] quelle que
 * soit la réponse. Sans question avant Android 13, ni quand la personne a déjà répondu.
 */
@Composable
fun rememberNotificationRequest(then: () -> Unit = {}): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(RequestPermission()) { then() }
    return {
        val needsAnswer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsAnswer) launcher.launch(Manifest.permission.POST_NOTIFICATIONS) else then()
    }
}
