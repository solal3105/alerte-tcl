package com.alertetcl.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.UserAgent
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/** Le client réseau, avec le moteur de la plateforme. */
internal expect fun platformClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient

/** Singleton HTTP client utilisé par tous les services. */
object HttpClientProvider {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    val client: HttpClient by lazy {
        platformClient {
            install(ContentNegotiation) { json(json) }
            install(UserAgent) { agent = NetworkConfiguration.USER_AGENT }
            install(HttpTimeout) {
                within(NetworkConfiguration.HEAVY_TIMEOUT_SECONDS)
                // Android refrappe à la porte d'un serveur après une, trois et sept secondes, puis plus avant la quinzième : autant repartir
                connectTimeoutMillis = 8_000
            }
            install(Logging) {
                level = LogLevel.NONE
                logger = object : Logger {
                    override fun log(message: String) { /* noop */ }
                }
            }
            expectSuccess = false
        }
    }
}
