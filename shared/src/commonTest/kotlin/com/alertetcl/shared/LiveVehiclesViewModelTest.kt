package com.alertetcl.shared

import com.alertetcl.shared.services.SiriLiteService
import com.alertetcl.shared.viewmodels.LiveVehiclesViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class LiveVehiclesViewModelTest {
    @BeforeTest
    fun setMainThread() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun resetMainThread() = Dispatchers.resetMain()

    /** Quitter la carte pendant une demande n'est pas une panne : au retour, elle n'en annonce aucune. */
    @Test
    fun leavingTheMapWhileItAsksIsNoError() = runTest {
        val asked = CompletableDeferred<Unit>()
        val silent = HttpClient(MockEngine { asked.complete(Unit); awaitCancellation() }) { install(HttpTimeout) }
        val viewModel = LiveVehiclesViewModel(SiriLiteService(silent))
        viewModel.startPolling()
        asked.await()
        viewModel.stopPolling()
        viewModel.isLoading.first { !it }
        assertNull(viewModel.errorMessage.value)
    }

    /** Au lancement, les positions se demandent avant que la carte se dessine, et elle n'a pas à les redemander. */
    @Test
    fun theFirstPositionsDoNotWaitForTheMap() = runTest {
        var requests = 0
        val asked = CompletableDeferred<Unit>()
        val refusing = HttpClient(MockEngine {
            requests++
            asked.complete(Unit)
            respondError(HttpStatusCode.ServiceUnavailable)
        }) { install(HttpTimeout) }
        val viewModel = LiveVehiclesViewModel(SiriLiteService(refusing))
        asked.await()
        viewModel.startPolling()
        viewModel.errorMessage.first { it != null }
        viewModel.stopPolling()
        assertEquals(1, requests)
    }
}
