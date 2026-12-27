package com.alertetcl.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.okhttp.OkHttp
import okhttp3.Dispatcher

/** De lui-même, OkHttp n'envoie que cinq demandes à la fois au même serveur, et un grand arrêt en fait une trentaine : une par quai. */
internal actual fun platformClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(OkHttp) {
    engine {
        config { dispatcher(Dispatcher().apply { maxRequestsPerHost = maxRequests }) }
    }
    configure()
}
