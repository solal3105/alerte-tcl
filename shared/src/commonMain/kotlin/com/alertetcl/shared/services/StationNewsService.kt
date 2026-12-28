package com.alertetcl.shared.services

import com.alertetcl.shared.models.StationNews
import com.alertetcl.shared.models.StationOutagesFile
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.SharedRequest
import com.alertetcl.shared.network.askRelay
import com.alertetcl.shared.network.safeDecode
import io.ktor.client.call.body
import kotlinx.datetime.Clock
import kotlin.concurrent.Volatile

/** Les ascenseurs et escaliers mécaniques indisponibles, relayés par le proxy (`/equipements`). Un format inconnu est ignoré. */
class StationNewsService {
    private val client = HttpClientProvider.client
    private val request = SharedRequest(request = ::download)

    @Volatile
    private var latest: StationNews? = null

    /** Une lecture sert cinq minutes, quel que soit le nombre d'écrans qui la demandent. */
    @Throws(Exception::class)
    suspend fun fetch(): StationNews =
        latest?.takeUnless { it.isOutdated(Clock.System.now().epochSeconds) } ?: request.get()

    private suspend fun download(): StationNews {
        val response = client.askRelay("/equipements")
        val file: StationOutagesFile = safeDecode { response.body() }
        val usable = file.takeIf { it.format == SUPPORTED_FORMAT } ?: StationOutagesFile(SUPPORTED_FORMAT)
        val news = StationNews(usable, TransitStopService.shared.finder().stops, Clock.System.now().epochSeconds)
        latest = news
        return news
    }

    companion object {
        private const val SUPPORTED_FORMAT = 1
        val shared = StationNewsService()
    }
}
