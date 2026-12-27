package com.alertetcl.android.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/** Fait [work] tant que l'écran se voit, et le reprend du début quand on y revient : en arrière-plan, plus rien ne se demande au réseau. */
@Composable
internal fun WhileShown(vararg keys: Any?, work: suspend CoroutineScope.() -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, *keys) { lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED, work) }
}

/** L'heure en millisecondes, relue toutes les [everyMs] tant que l'écran se voit. */
@Composable
internal fun rememberNow(everyMs: Long): LongState {
    val now = remember { mutableLongStateOf(System.currentTimeMillis()) }
    WhileShown {
        while (true) {
            now.longValue = System.currentTimeMillis()
            delay(everyMs)
        }
    }
    return now
}
