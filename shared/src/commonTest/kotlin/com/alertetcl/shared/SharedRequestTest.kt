package com.alertetcl.shared

import com.alertetcl.shared.network.SharedRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Une demande que plusieurs écrans font à la fois ne part qu'une fois. */
@OptIn(ExperimentalCoroutinesApi::class)
class SharedRequestTest {
    private var sent = 0
    private var isDown = false

    private fun TestScope.request() = SharedRequest(CoroutineScope(SupervisorJob() + StandardTestDispatcher(testScheduler))) {
        sent++
        delay(400)
        if (isDown) error("Pas de réseau")
        "réponse $sent"
    }

    @Test
    fun oneRequestAnswersEveryoneAtOnce() = runTest {
        val request = request()
        val answers = List(30) { async { request.get() } }.awaitAll()
        assertEquals(List(30) { "réponse 1" }, answers)
        // La suivante repart : c'est à celui qui demande de garder la réponse
        assertEquals("réponse 2", request.get())
    }

    @Test
    fun aFailureIsSharedToo() = runTest {
        isDown = true
        val request = request()
        val answers = List(30) { async { runCatching { request.get() } } }.awaitAll()
        assertTrue(answers.all { it.isFailure })
        assertEquals(1, sent)
        isDown = false
        assertEquals("réponse 2", request.get())
    }

    @Test
    fun theOneWhoLeavesDoesNotStopTheOthers() = runTest {
        val request = request()
        val first = launch { request.get() }
        runCurrent()
        val second = async { request.get() }
        runCurrent()
        first.cancel()
        assertEquals("réponse 1", second.await())
    }
}
