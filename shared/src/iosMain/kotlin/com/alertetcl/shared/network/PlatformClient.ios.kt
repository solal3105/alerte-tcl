package com.alertetcl.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSURLErrorNotConnectedToInternet

internal actual fun platformClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Darwin) { configure() }

@PublishedApi
internal actual fun isOffline(error: Throwable): Boolean = (error as? DarwinHttpRequestException)?.origin?.code == NSURLErrorNotConnectedToInternet
