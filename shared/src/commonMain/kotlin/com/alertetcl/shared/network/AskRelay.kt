package com.alertetcl.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode

/**
 * La réponse du relais à [path], une de ses routes en direct (`liveRoute`). Il en donne toujours une en quelques secondes, quitte à dire que
 * Grand Lyon se tait : sans réponse, c'est donc le réseau qui manque, même si le téléphone croit encore capter ([ApiError.Offline]).
 */
internal suspend fun HttpClient.askRelay(path: String, seconds: Long = NetworkConfiguration.FAST_TIMEOUT_SECONDS): HttpResponse {
    val response = try {
        safeRequest { get(NetworkConfiguration.PROXY_BASE_URL + path) { timeout { within(seconds) } } }
    } catch (_: ApiError.NetworkError) {
        PhoneNetwork.lost()
        throw ApiError.Offline
    }
    when (response.status) {
        HttpStatusCode.OK -> return response
        HttpStatusCode.Unauthorized -> throw ApiError.Unauthorized
        else -> throw ApiError.HttpError(response.status.value)
    }
}
