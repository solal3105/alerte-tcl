package com.alertetcl.android.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

/**
 * La page du dessus d'une pile de [depth] pages. Celles qu'elle couvre gardent l'endroit où on lisait et ce qu'on y avait choisi, tout ce
 * qui y est `rememberSaveable`, et les retrouvent quand on y revient. Celle qu'on quitte ne laisse rien à la suivante.
 */
@Composable
internal fun StackedPage(depth: Int, content: @Composable () -> Unit) {
    val pages = rememberSaveableStateHolder()
    pages.SaveableStateProvider(depth, content)
    LaunchedEffect(depth) { pages.removeState(depth + 1) }
}
