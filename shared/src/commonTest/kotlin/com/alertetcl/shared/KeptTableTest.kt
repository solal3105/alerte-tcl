package com.alertetcl.shared

import com.alertetcl.shared.services.KeptTable
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** Les codes des lignes et leurs terminus, que la carte et la fiche d'un arrêt attendaient à chaque lancement. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeptTableTest {
    private val names = mapOf("3082" to "213", "4252" to "C202")
    private var disk: String? = null
    private var day = 0L

    /** Ce que répond le réseau ; rien quand il est en panne. */
    private var network: Map<String, String>? = names

    /** Un lancement de l'application : elle n'a plus rien en mémoire. */
    private fun TestScope.launchApp() = KeptTable(
        file = "essai",
        read = { disk },
        write = { _, text -> disk = text; true },
        now = { 1_800_000_000 + day * 86_400 },
        dispatcher = StandardTestDispatcher(testScheduler)
    ) { network ?: error("Pas de réseau") }

    @Test
    fun theNextLaunchKnowsItWithoutNetwork() = runTest {
        assertEquals(names, launchApp().get())
        network = null
        assertEquals(names, launchApp().get())
    }

    @Test
    fun nobodyWaitsForANetworkThatDoesNotAnswer() = runTest {
        network = null
        val table = launchApp()
        assertEquals(emptyMap(), table.get())
        assertEquals(0, currentTime)
        network = names
        assertEquals(names, table.get())
    }

    @Test
    fun anIncompleteAnswerForgetsNothing() = runTest {
        launchApp().get()
        day = 3
        network = mapOf("3082" to "214")
        val table = launchApp()
        table.get()
        advanceUntilIdle()
        assertEquals(mapOf("3082" to "214", "4252" to "C202"), table.get())
        // Une réponse vide est une panne
        day = 6
        network = emptyMap()
        val later = launchApp()
        later.get()
        advanceUntilIdle()
        assertEquals(mapOf("3082" to "214", "4252" to "C202"), later.get())
    }
}
