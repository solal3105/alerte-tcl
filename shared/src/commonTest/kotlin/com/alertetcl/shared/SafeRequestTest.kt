package com.alertetcl.shared

import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.wholeLayer
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.writeStringUtf8
import io.ktor.utils.io.writer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SafeRequestTest {
    @Serializable
    private class Place(val id: Int)

    /** Le fil qui dessine l'écran : il compte combien de fois on le dérange. */
    private class InterfaceThread : CoroutineDispatcher() {
        var interruptions = 0
            private set

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            interruptions++
            Dispatchers.Default.dispatch(context, block)
        }
    }

    /** Cent morceaux qui arrivent l'un après l'autre, comme sur un vrai réseau. */
    private val client = HttpClient(MockEngine {
        val answer = CoroutineScope(Dispatchers.Default).writer {
            suspend fun send(piece: String) {
                channel.writeStringUtf8(piece)
                channel.flush()
                delay(1)
            }
            send("""{"numberMatched":100,"features":[{"id":1}""")
            for (id in 2..100) send(""",{"id":$id}""")
            send("]}")
        }
        respond(answer.channel, headers = headersOf(HttpHeaders.ContentType, "application/json"))
    }) {
        install(HttpTimeout)
        install(ContentNegotiation) { json(HttpClientProvider.json) }
    }

    @Test
    fun aLongAnswerIsReadAwayFromTheInterface() = runTest {
        val screen = InterfaceThread()
        val places = withContext(screen) { client.wholeLayer("https://exemple.fr/couche") { place: Place -> place.id } }
        assertEquals((1..100).toList(), places)
        assertTrue(screen.interruptions < 10, "${screen.interruptions} interruptions")
    }
}
