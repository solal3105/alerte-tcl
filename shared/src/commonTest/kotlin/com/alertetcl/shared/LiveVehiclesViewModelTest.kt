package com.alertetcl.shared

import com.alertetcl.shared.services.SiriLiteService
import com.alertetcl.shared.viewmodels.LiveVehiclesViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.plugins.HttpTimeout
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
}
