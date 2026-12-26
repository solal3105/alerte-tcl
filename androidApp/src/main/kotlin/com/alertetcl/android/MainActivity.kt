package com.alertetcl.android

import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.alertetcl.android.ui.AlerteTCLApp
import com.alertetcl.android.ui.theme.AlerteTCLTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Sous les barres du téléphone, comme Android 15 l'impose déjà
        enableEdgeToEdge()
        if (BuildConfig.DEBUG) {
            // Mode démo (adb shell am start ... --es demo <cas>) : états simulés
            // pour capture d'écran, cf. DemoShowcase (parité iOS -demo).
            com.alertetcl.shared.util.DemoShowcase.current = intent?.getStringExtra("demo")
        }
        val initialRoute = intent?.getStringExtra(EXTRA_INITIAL_ROUTE)
        val openLine = intent?.getStringExtra(EXTRA_LINE)
        var isReady = false
        setContent {
            AlerteTCLTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    AlerteTCLApp(initialRoute = initialRoute, openLine = openLine, onReady = { isReady = true })
                }
            }
        }
        keepSplashUntil { isReady }
    }

    /** L'écran de démarrage, avec l'icône, reste là tant que l'application n'a rien à montrer : sinon, un écran vide passe entre les deux. */
    private fun keepSplashUntil(isReady: () -> Boolean) {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw() = isReady().also { if (it) content.viewTreeObserver.removeOnPreDrawListener(this) }
        })
    }

    override fun onResume() {
        super.onResume()
        // N-02: clear badge TCL uniquement (parité iOS setBadgeCount(0))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val nm = getSystemService(NotificationManager::class.java)
            nm?.activeNotifications
                ?.filter { it.notification.channelId == com.alertetcl.android.notifications.NotificationChannels.ALERTS_CHANNEL_ID }
                ?.forEach { nm.cancel(it.tag, it.id) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_INITIAL_ROUTE)?.let {
            setIntent(intent)
            recreate()
        }
    }

    companion object {
        const val EXTRA_INITIAL_ROUTE = "initial_route"
        const val EXTRA_PARKING_ID = "parking_id"
        /** Ligne dont la page s'ouvre dans « Lignes et horaires » (notification d'une alerte). */
        const val EXTRA_LINE = "line"
    }
}
