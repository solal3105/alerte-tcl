package com.alertetcl.shared.network

import com.alertetcl.shared.network.dto.LayerPage
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode

/**
 * Tout ce que contient une couche de Grand Lyon, page par page à partir de [firstPage] : [item] range chacune avant de demander la
 * suivante. S'en tenir à la première ferait disparaître, sans un mot, ce qui la dépasse.
 *
 * Grand Lyon ne compresse pas ses couches : une page pèse souvent plus d'un mégaoctet, long à recevoir sur un réseau lent. On
 * n'abandonne donc que s'il se tait ou au bout d'une minute, pas parce que la page est encore en train d'arriver.
 */
internal suspend inline fun <reified Feature, Item : Any> HttpClient.wholeLayer(
    firstPage: String,
    crossinline item: (Feature) -> Item?
): List<Item> {
    val items = mutableListOf<Item>()
    var read = 0
    do {
        val response = safeRequest {
            get(if (read == 0) firstPage else "$firstPage&startIndex=$read") {
                timeout { requestTimeoutMillis = NetworkConfiguration.DOWNLOAD_TIMEOUT_SECONDS * 1000 }
            }
        }
        if (response.status != HttpStatusCode.OK) throw ApiError.HttpError(response.status.value)
        val page = safeDecode { response.body<LayerPage<Feature>>().also { it.features.mapNotNullTo(items) { place -> item(place) } } }
        read += page.features.size
        check(page.features.isNotEmpty() || read >= page.numberMatched) { "$read éléments reçus sur ${page.numberMatched}" }
    } while (read < page.numberMatched)
    return items
}
