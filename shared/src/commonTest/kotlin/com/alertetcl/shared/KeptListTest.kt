package com.alertetcl.shared

import com.alertetcl.shared.services.KeptList
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ce que le téléphone garde du réseau d'un lancement à l'autre : la carte est complète tout de suite, et Grand Lyon peu sollicité. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeptListTest {
    private var disk: String? = null
    private var day = 0L
    private var requests = 0

    /** Ce que répond le réseau ; rien quand il est en panne. */
    private var network: List<String>? = listOf("Bellecour", "Perrache")

    /** Un lancement de l'application : elle n'a plus rien en mémoire. */
    private fun TestScope.launchApp(embedded: List<String>? = null) = KeptList(
        file = "essai",
        columns = { listOf(it, "${it.length}") },
        item = { (name, _) -> name },
        embedded = { embedded },
        read = { disk },
        write = { _, text -> disk = text; true },
        now = { 1_800_000_000 + day * 86_400 },
        dispatcher = StandardTestDispatcher(testScheduler)
    ) {
        requests++
        network ?: error("Pas de réseau")
    }

    @Test
    fun theNextLaunchNeedsNoNetwork() = runTest {
        assertEquals(listOf("Bellecour", "Perrache"), launchApp().get())
        network = null
        assertEquals(listOf("Bellecour", "Perrache"), launchApp().get())
        advanceUntilIdle()
        assertEquals(1, requests)
    }

    @Test
    fun whatThePhoneKeepsNeverWaitsForTheNetwork() = runTest {
        network = null
        val stops = launchApp()
        val loading = async { stops.get() }
        advanceTimeBy(1_000)
        assertNull(stops.kept(), "au tout premier lancement, il n'a rien")
        network = listOf("Bellecour")
        loading.await()
        assertEquals(network, stops.kept())
        network = null
        assertEquals(listOf("Bellecour"), launchApp().kept())
        assertEquals(2, requests)
    }

    @Test
    fun anOldListIsShownAtOnceAndRenewedOnceTheAppIsRunning() = runTest {
        launchApp().get()
        day = 3
        network = listOf("Bellecour", "Part-Dieu")
        val stops = launchApp()
        assertEquals(listOf("Bellecour", "Perrache"), stops.get())
        assertEquals(1, requests)
        // Redemandée plusieurs fois avant d'arriver, elle n'est téléchargée qu'une fois
        stops.get()
        advanceUntilIdle()
        assertEquals(30_000, currentTime)
        assertEquals(2, requests)
        assertEquals(network, stops.get())
        assertEquals(network, launchApp().get())
        advanceUntilIdle()
        assertEquals(2, requests)
    }

    @Test
    fun aVeryOldListIsOnlyShownWithoutNetwork() = runTest {
        launchApp().get()
        day = 30
        network = null
        assertEquals(listOf("Bellecour", "Perrache"), launchApp().get())
        network = listOf("Part-Dieu")
        assertEquals(network, launchApp().get())
    }

    @Test
    fun theFirstLoadIsTriedAgainUntilTheNetworkAnswers() = runTest {
        network = null
        val stops = async { launchApp().get() }
        advanceTimeBy(20_001)
        assertEquals(3, requests)
        advanceTimeBy(600_000)
        assertEquals(13, requests)
        assertTrue(stops.isActive)
        network = listOf("Bellecour")
        assertEquals(network, stops.await())
        assertEquals(14, requests)
    }

    @Test
    fun theEmbeddedListOnlyFillsIn() = runTest {
        network = null
        val lines = launchApp(embedded = listOf("Gerland"))
        assertEquals(listOf("Gerland"), lines.get())
        assertNull(disk)
        network = listOf("Bellecour")
        assertEquals(network, lines.get())
    }

    @Test
    fun anEmptyAnswerOrADamagedFileIsNotKept() = runTest {
        launchApp().get()
        day = 3
        network = emptyList()
        launchApp().get()
        advanceUntilIdle()
        assertEquals(listOf("Bellecour", "Perrache"), launchApp().get())

        disk = "n'importe quoi"
        network = listOf("Part-Dieu")
        assertEquals(network, launchApp().get())
    }

    @Test
    fun aNameCannotBreakTheFile() = runTest {
        network = listOf("Saxe\tGambetta", "Vieux\nLyon")
        launchApp().get()
        assertEquals(listOf("Saxe Gambetta", "Vieux Lyon"), launchApp().get())
    }
}
