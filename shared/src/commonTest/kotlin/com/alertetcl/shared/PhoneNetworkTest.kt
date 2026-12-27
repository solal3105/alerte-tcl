package com.alertetcl.shared

import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.network.PhoneNetwork
import com.alertetcl.shared.network.RetryPace
import com.alertetcl.shared.network.askRelay
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.network.untilAnswered
import com.alertetcl.shared.network.within
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class PhoneNetworkTest {
    @AfterTest
    fun backInTheStreet() = PhoneNetwork.answered()

    /** Dans le métro, on redemande toutes les trois secondes ; une panne de serveur ne dit pas que le réseau est revenu. */
    @Test
    fun withoutNetworkEverythingIsAskedAgainSoon() = runTest {
        assertEquals(60_000L, PhoneNetwork.pauseMs(60_000))
        PhoneNetwork.lost()
        assertEquals(3_000L, PhoneNetwork.pauseMs(60_000))
        assertEquals(1_000L, PhoneNetwork.pauseMs(1_000))
        assertFailsWith<ApiError.NetworkError> { safeRequest { error("Le serveur ne répond pas") } }
        assertEquals(3_000L, PhoneNetwork.pauseMs(60_000))
        safeRequest { "réponse" }
        assertEquals(60_000L, PhoneNetwork.pauseMs(60_000))
    }

    /** Au fond d'un tunnel, le téléphone croit parfois encore capter : le relais répondant toujours, son silence dit que le réseau manque. */
    @Test
    fun aRelayThatStaysSilentMeansNoNetwork() = runTest {
        var isUnderground = true
        val client = HttpClient(MockEngine {
            check(!isUnderground) { "Délai dépassé" }
            respondError(HttpStatusCode.BadGateway)
        }) { install(HttpTimeout) }
        assertFailsWith<ApiError.Offline> { client.askRelay("/vehicles") }
        assertEquals(3_000L, PhoneNetwork.pauseMs(60_000))
        isUnderground = false
        assertFailsWith<ApiError.HttpError> { client.askRelay("/vehicles") }
        assertEquals(60_000L, PhoneNetwork.pauseMs(60_000))
    }

    /** Une connexion muette ne se remarque que si le silence du serveur arrête la demande avant sa durée totale. */
    @Test
    fun silenceEndsARequestBeforeItsTimeIsUp() {
        for (seconds in listOf(8L, 12L, 18L, 60L)) {
            val limits = HttpTimeout.HttpTimeoutCapabilityConfiguration().apply { within(seconds) }
            assertEquals(seconds * 1000, limits.requestTimeoutMillis)
            assertEquals(minOf(seconds - 2, 18) * 1000, limits.socketTimeoutMillis)
        }
    }

    /** Un serveur en panne se redemande de moins en moins souvent, sans que les minutes passées sans réseau ne comptent. */
    @Test
    fun aFailingServerIsAskedLessAndLessOften() {
        val pace = RetryPace()
        assertEquals(5_000L, pace.nextMs())
        PhoneNetwork.lost()
        repeat(10) { assertEquals(3_000L, pace.nextMs()) }
        PhoneNetwork.answered()
        assertEquals(listOf(15_000L, 45_000L, 60_000L, 60_000L), List(4) { pace.nextMs() })
    }

    /** Dix minutes sous terre, puis la rue : la réponse est là trois secondes plus tard au plus. */
    @Test
    fun whatIsMissingComesBackWithTheNetwork() = runTest {
        var isUnderground = true
        val index = async {
            untilAnswered {
                if (isUnderground) {
                    PhoneNetwork.lost()
                    throw ApiError.Offline
                }
                "lignes"
            }
        }
        advanceTimeBy(600_000)
        assertTrue(index.isActive)
        isUnderground = false
        advanceTimeBy(3_001)
        assertTrue(index.isCompleted)
        assertEquals("lignes", index.await())
    }
}
