package com.alertetcl.android.ui.map

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.alertetcl.shared.models.LocationRefusal
import kotlinx.coroutines.launch
import org.maplibre.android.maps.MapLibreMap

/**
 * Le bouton « Ma position » d'une carte : il l'amène là où l'on est, en demandant la position au besoin. Quand le téléphone ne la demande
 * plus, ou que sa localisation est coupée, il le dit et mène au réglage : un bouton qui ne fait rien a l'air cassé.
 */
@Composable
internal fun LocateButton(map: MapLibreMap?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentMap by rememberUpdatedState(map)
    var refusal by remember { mutableStateOf<LocationRefusal?>(null) }
    var wasAskedAgain by remember { mutableStateOf(false) }

    fun locate() {
        if (isPhoneLocated(context)) currentMap?.let { scope.launch { centerOnUser(context, it) } } else refusal = LocationRefusal.PHONE
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (hasLocationPermission(context)) locate()
        // Après deux refus, Android répond non de lui-même, sans rien demander
        else if (!wasAskedAgain && !asksAgain(context)) refusal = LocationRefusal.APP
    }
    // De retour des réglages : la carte y va d'elle-même si la position est là maintenant
    val settings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (isPhoneLocated(context)) locate()
    }

    MapCircleFab(icon = Icons.Filled.MyLocation, contentDesc = "Ma position") {
        if (hasLocationPermission(context)) locate()
        else {
            wasAskedAgain = asksAgain(context)
            permission.launch(LOCATION_PERMISSIONS)
        }
    }

    refusal?.let { shown ->
        AlertDialog(
            onDismissRequest = { refusal = null },
            title = { Text(LocationRefusal.TITLE) },
            text = { Text(shown.body) },
            confirmButton = {
                TextButton(onClick = {
                    refusal = null
                    // Quelques téléphones n'ont pas cet écran de réglages
                    runCatching { settings.launch(settingsFor(shown, context)) }
                }) { Text(LocationRefusal.SETTINGS) }
            },
            dismissButton = { TextButton(onClick = { refusal = null }) { Text(LocationRefusal.LATER) } }
        )
    }
}

/** Android reposera la question : vrai seulement après un premier refus. */
private fun asksAgain(context: Context): Boolean =
    context is Activity && LOCATION_PERMISSIONS.any(context::shouldShowRequestPermissionRationale)

private fun settingsFor(refusal: LocationRefusal, context: Context): Intent = when (refusal) {
    LocationRefusal.APP -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
    LocationRefusal.PHONE -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
}
