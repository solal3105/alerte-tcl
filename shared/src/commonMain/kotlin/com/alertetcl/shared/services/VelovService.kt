package com.alertetcl.shared.services

import com.alertetcl.shared.models.VelovResponse
import com.alertetcl.shared.models.VelovStation
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.askRelay
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.util.DemoShowcase
import io.ktor.client.call.body
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock

/** Stations Vélo'v avec leur disponibilité, relayées par le proxy (`/velov`, rafraîchi toutes les minutes). */
class VelovService {
    private val client = HttpClientProvider.client

    private val mutex = Mutex()
    private var cached: List<VelovStation>? = null
    private var fetchedAtEpoch = 0L

    @Throws(Exception::class)
    suspend fun fetchStations(forceRefresh: Boolean = false): List<VelovStation> {
        if (DemoShowcase.isActive) return DemoShowcase.velovStations()
        if (!forceRefresh) {
            mutex.withLock {
                val stations = cached
                if (stations != null && Clock.System.now().epochSeconds - fetchedAtEpoch < CACHE_SECONDS) return stations
            }
        }
        val response = client.askRelay("/velov")
        val body: VelovResponse = safeDecode { response.body() }
        mutex.withLock {
            cached = body.stations
            fetchedAtEpoch = Clock.System.now().epochSeconds
        }
        return body.stations
    }

    companion object {
        private const val CACHE_SECONDS = 60L
        val shared = VelovService()
    }
}
