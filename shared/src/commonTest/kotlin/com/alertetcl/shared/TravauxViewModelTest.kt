package com.alertetcl.shared

import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.services.TravauxService
import com.alertetcl.shared.viewmodels.TravauxViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TravauxViewModelTest {
    /** Les deux premières demandes échouent ; la troisième trouve un chantier. */
    private var asked = 0
    private val viewModel = TravauxViewModel(TravauxService(HttpClient(MockEngine {
        if (++asked < 3) error("Pas de réseau")
        respond(
            """{"features":[{"id":"a","geometry":{"type":"Point","coordinates":[4.85,45.76]},"properties":{}}],"numberMatched":1}""",
            headers = headersOf(HttpHeaders.ContentType, "application/json")
        )
    }) {
        install(HttpTimeout)
        install(ContentNegotiation) { json(HttpClientProvider.json) }
    }))

    /** Ouverte sous terre, la carte se remplit d'elle-même ; revenir dessus ne redemande rien. */
    @Test
    fun theWorksArriveWithoutTouchingAnything() = runTest {
        viewModel.load()
        assertEquals(listOf("a"), viewModel.travaux.value.map { it.id })
        assertNull(viewModel.errorMessage.value)
        viewModel.load()
        assertEquals(3, asked)
    }
}
