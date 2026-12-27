package com.alertetcl.shared.services

import com.alertetcl.shared.network.ApiError
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.NetworkConfiguration
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.network.within
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.serialization.Serializable

/**
 * Le nom commercial des lignes que le flux SIRI désigne par un code interne : « 3082 » pour la 213, « 4252 » pour la C202. Le relais le lit
 * dans les tracés de Grand Lyon (`code_ligne`). Les véhicules attendent cette table pour se montrer.
 */
class LineMappingService {
    private val client = HttpClientProvider.client
    private val url = NetworkConfiguration.PROXY_BASE_URL + "/line-mapping"
    private val names = KeptTable("codes-lignes.txt", fetch = ::download)

    /** Code interne → nom commercial. */
    @Throws(Exception::class)
    suspend fun loadMapping(): Map<String, String> = MISSING_FROM_TRACES + names.get()

    private suspend fun download(): Map<String, String> {
        val resp = safeRequest {
            client.get(url) { timeout { within(NetworkConfiguration.SHARED_TIMEOUT_SECONDS) } }
        }
        if (resp.status != HttpStatusCode.OK) throw ApiError.HttpError(resp.status.value)
        return safeDecode { resp.body<LineMappingResponse>().mapping }
    }

    companion object {
        val shared = LineMappingService()

        /** Le Navigône N1 n'a pas de tracé dans ces couches. */
        private val MISSING_FROM_TRACES = mapOf("7601" to "N1")
    }
}

@Serializable
private data class LineMappingResponse(val mapping: Map<String, String>)
