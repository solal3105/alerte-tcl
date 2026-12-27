package com.alertetcl.shared

import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.models.TimetableLineSummary
import com.alertetcl.shared.services.KeptIndex
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Les lignes du réseau, connues dès le lancement et sans réseau : « Mes lignes » ne se vide pas dans le métro. */
@OptIn(ExperimentalCoroutinesApi::class)
class KeptIndexTest {
    private val monday = index("lundi", "A", "21")
    private val tuesday = index("mardi", "A", "121")

    private var disk: String? = null
    private var hour = 0L
    private var requests = 0

    /** Ce que répond le réseau ; rien quand il est en panne. */
    private var network: TimetableIndex? = monday
    private val received = mutableListOf<TimetableIndex>()

    private fun index(day: String, vararg lines: String) = TimetableIndex(
        generatedAt = day, validFrom = "2026-12-27", validTo = "2027-02-26", lines = lines.map { TimetableLineSummary(it, key = it) }
    )

    /** Un lancement de l'application : elle n'a plus rien en mémoire. */
    private fun TestScope.launchApp() = KeptIndex(
        onNew = { received += it },
        read = { disk },
        write = { _, text -> disk = text; true },
        now = { 1_800_000_000 + hour * 3600 },
        dispatcher = StandardTestDispatcher(testScheduler)
    ) {
        requests++
        delay(400)
        network ?: error("Pas de réseau")
    }

    @Test
    fun theNextLaunchKnowsTheLinesBeforeTheNetworkAnswers() = runTest {
        launchApp().get()
        hour = 24
        network = tuesday
        val index = launchApp()
        val asked = async { index.get() }
        runCurrent()
        assertEquals(monday, index.current.value)
        assertEquals(tuesday, asked.await())
        assertEquals(tuesday, index.current.value)
        assertEquals(listOf(monday, monday, tuesday), received)
    }

    @Test
    fun withoutNetworkTheKeptOneServesUntilTheNetworkIsBack() = runTest {
        launchApp().get()
        hour = 24
        network = null
        val index = launchApp()
        assertEquals(monday, index.get())
        network = tuesday
        assertEquals(tuesday, index.get())
        // Il servira au lancement suivant
        network = null
        assertEquals(tuesday, launchApp().get())
    }

    @Test
    fun theVeryFirstOneIsAwaitedUntilTheNetworkAnswers() = runTest {
        network = null
        val index = launchApp()
        assertTrue(runCatching { index.get() }.isFailure)
        assertNull(index.current.value)
        val awaited = async { index.await() }
        advanceTimeBy(60_000)
        assertTrue(awaited.isActive)
        network = monday
        assertEquals(monday, awaited.await())
    }

    @Test
    fun theKeptOneIsNotTakenForTheNetworkOne() = runTest {
        launchApp().get()
        hour = 24
        network = null
        val index = launchApp()
        // Une ligne toute neuve n'y est pas encore : on ne la retire pas des filtres sur la foi de l'ancien
        val awaited = async { index.await() }
        advanceTimeBy(60_000)
        assertEquals(monday, index.current.value)
        assertTrue(awaited.isActive)
        network = tuesday
        assertEquals(tuesday, awaited.await())
    }

    @Test
    fun itIsAskedOnceAnHourHoweverManyScreensWantIt() = runTest {
        val index = launchApp()
        assertEquals(List(30) { monday }, List(30) { async { index.get() } }.awaitAll())
        index.await()
        assertEquals(1, requests)
        hour = 1
        index.get()
        assertEquals(2, requests)
        // Le même qu'avant : rien à refaire
        assertEquals(listOf(monday), received)
    }

    @Test
    fun aDamagedFileIsAskedAgain() = runTest {
        disk = "n'importe quoi"
        assertEquals(monday, launchApp().get())
        assertEquals(listOf(monday), received)
    }
}
