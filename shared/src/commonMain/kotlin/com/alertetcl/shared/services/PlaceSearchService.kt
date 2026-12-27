package com.alertetcl.shared.services

import com.alertetcl.shared.models.VelovPlace
import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.network.within
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

/**
 * Recherche d'adresses et de lieux nommés pour « Où allez-vous ? », auprès du service public de
 * géocodage de l'IGN (Géoplateforme, qui reprend la Base Adresse Nationale ; gratuit, sans compte).
 * Seul le texte tapé part : ni la position ni rien d'autre sur la personne. Les lieux loin de Lyon sont
 * écartés ([VelovPlace.fromGeocoder]).
 */
class PlaceSearchService {
    private val client = HttpClientProvider.client
    private val json = HttpClientProvider.json

    @Throws(Exception::class)
    suspend fun search(query: String): List<VelovPlace> {
        val response = safeRequest {
            client.get(URL) {
                parameter("q", query)
                parameter("index", "address,poi")
                parameter("limit", LIMIT)
                timeout { within(NetworkConfiguration.FAST_TIMEOUT_SECONDS) }
            }
        }
        if (response.status != HttpStatusCode.OK) throw ApiError.HttpError(response.status.value)
        return safeDecode {
            val features = (json.parseToJsonElement(response.bodyAsText()) as? JsonObject)?.get("features") as? JsonArray
            features?.let { VelovPlace.fromGeocoder(it) }.orEmpty()
        }
    }

    companion object {
        private const val URL = "https://data.geopf.fr/geocodage/search"

        /** Assez de réponses pour qu'il en reste après avoir écarté celles d'autres régions. */
        private const val LIMIT = 20

        val shared = PlaceSearchService()
    }
}
