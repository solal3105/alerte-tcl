package com.alertetcl.shared

import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.models.ParkingType
import com.alertetcl.shared.services.ParkingService
import com.alertetcl.shared.viewmodels.ParkingViewModel
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.HttpTimeout
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ParkingViewModelTest {
    @BeforeTest
    fun setMainThread() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun resetMainThread() = Dispatchers.resetMain()

    /** `runTest` échoue si une erreur sort d'une coroutine : c'est ce qui fermait l'application Android sans réseau. */
    @Test
    fun aMissingNetworkIsReportedAndNothingFalls() = runTest {
        val offline = HttpClient(MockEngine { error("Pas de réseau") }) { install(HttpTimeout) }
        val viewModel = ParkingViewModel(parkingService = ParkingService(offline))
        viewModel.setType(ParkingType.BIKE)
        viewModel.loadInRegion(GeoRegion(LatLng(45.76, 4.85), 0.01, 0.01))
        assertNotNull(viewModel.errorMessage.first { it != null })
        viewModel.isLoading.first { !it }
        advanceUntilIdle()
    }

    /** Une demande que la bibliothèque du réseau annule d'elle-même est une panne : la barre resterait sinon pour toujours. */
    @Test
    fun aRequestLostOnTheWayEndsTheLoading() = runTest {
        val lost = HttpClient(MockEngine { throw CancellationException("Perdue en route") }) { install(HttpTimeout) }
        val viewModel = ParkingViewModel(parkingService = ParkingService(lost))
        viewModel.setType(ParkingType.BIKE)
        viewModel.loadInRegion(GeoRegion(LatLng(45.76, 4.85), 0.01, 0.01)).join()
        assertNotNull(viewModel.errorMessage.value)
        assertFalse(viewModel.isLoading.value)
    }

    @Test
    fun theLoadingBarStaysWhenTheMapMovesDuringARequest() = runTest {
        val asked = Channel<Unit>(Channel.UNLIMITED)
        val answered = CompletableDeferred<Unit>()
        val slow = HttpClient(MockEngine {
            asked.send(Unit)
            answered.await()
            respondError(HttpStatusCode.ServiceUnavailable)
        }) { install(HttpTimeout) }
        val viewModel = ParkingViewModel(parkingService = ParkingService(slow))
        viewModel.setType(ParkingType.BIKE)
        val left = viewModel.loadInRegion(GeoRegion(LatLng(45.76, 4.85), 0.01, 0.01))
        asked.receive()
        val shown = viewModel.loadInRegion(GeoRegion(LatLng(45.78, 4.87), 0.01, 0.01))
        asked.receive()
        left.join()
        assertTrue(viewModel.isLoading.value)
        answered.complete(Unit)
        shown.join()
        assertFalse(viewModel.isLoading.value)
    }
}
