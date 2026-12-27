package com.alertetcl.shared.network

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.engine.darwin.DarwinHttpRequestException
import platform.Foundation.NSURLErrorCannotFindHost
import platform.Foundation.NSURLErrorDNSLookupFailed
import platform.Foundation.NSURLErrorDataNotAllowed
import platform.Foundation.NSURLErrorInternationalRoamingOff
import platform.Foundation.NSURLErrorNetworkConnectionLost
import platform.Foundation.NSURLErrorNotConnectedToInternet

internal actual fun platformClient(configure: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Darwin) { configure() }

/** Aucun réseau, un réseau qui ne mène à aucun serveur ou qui vient de se couper, des données mobiles refusées. */
private val withoutNetwork = setOf(
    NSURLErrorNotConnectedToInternet, NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed, NSURLErrorNetworkConnectionLost,
    NSURLErrorDataNotAllowed, NSURLErrorInternationalRoamingOff
)

/** Si une requête a échoué avec [errorCode] parce que le téléphone n'a pas de réseau ; les requêtes écrites en Swift le demandent aussi. */
fun PhoneNetwork.isMissing(errorCode: Long): Boolean = errorCode in withoutNetwork

@PublishedApi
internal actual fun isOffline(error: Throwable): Boolean =
    (error as? DarwinHttpRequestException)?.origin?.code?.let { PhoneNetwork.isMissing(it) } == true
