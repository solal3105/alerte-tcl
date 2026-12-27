package com.alertetcl.shared.services

import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.safeDecode
import com.alertetcl.shared.network.safeRequest
import com.alertetcl.shared.network.within
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable

/**
 * Recherche des photos de véhicules sur Wikimedia Commons (CC-BY-SA).
 * API publique, sans clé. Politique d'usage : https://www.mediawiki.org/wiki/API:Etiquette
 */
class WikimediaService {
    private val client = HttpClientProvider.client
    private val baseURL = "https://commons.wikimedia.org/w/api.php"

    private val mutex = Mutex()
    private val cache = mutableMapOf<String, List<String>>()

    /** Retourne les URLs de thumbnails (400 px) pour le modèle donné, triées par index. */
    suspend fun fetchPhotoUrls(model: String): List<String> {
        mutex.withLock { cache[model] }?.let { return it }
        val query = "$model TCL"
        return try {
            val resp = safeRequest {
                client.get(baseURL) {
                    url {
                        parameters.append("action", "query")
                        parameters.append("generator", "search")
                        parameters.append("gsrnamespace", "6")
                        parameters.append("gsrsearch", query)
                        parameters.append("gsrlimit", "8")
                        parameters.append("prop", "imageinfo")
                        parameters.append("iiprop", "url")
                        parameters.append("iiurlwidth", "400")
                        parameters.append("format", "json")
                    }
                    header("User-Agent", "AlerteTCL/1.0 (Android; contact@alertetcl.fr)")
                    timeout { within(8) }
                }
            }
            if (resp.status != HttpStatusCode.OK) return emptyList()
            val result = safeDecode { resp.body<WikimediaResponse>() }
            val urls = result.query?.pages?.values
                ?.sortedBy { it.index ?: Int.MAX_VALUE }
                ?.mapNotNull { it.imageinfo?.firstOrNull()?.thumburl }
                ?: emptyList()
            mutex.withLock { cache[model] = urls }
            urls
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            emptyList()
        }
    }

    // MARK: - DTOs

    @Serializable
    private data class WikimediaResponse(val query: WikimediaQuery? = null)

    @Serializable
    private data class WikimediaQuery(val pages: Map<String, WikimediaPage>? = null)

    @Serializable
    private data class WikimediaPage(
        val index: Int? = null,
        val imageinfo: List<WikimediaImageInfo>? = null
    )

    @Serializable
    private data class WikimediaImageInfo(val thumburl: String? = null)

    /**
     * Télécharge les bytes bruts d'une image via le client Ktor partagé.
     * Utilisé par Android pour contourner le réseau Coil (qui échoue sur upload.wikimedia.org).
     * iOS utilise URLSession directement via AsyncImage — comportement équivalent.
     */
    suspend fun fetchImageBytes(url: String): ByteArray? = try {
        val resp = safeRequest {
            client.get(url) {
                header("User-Agent", "AlerteTCL/1.0 (Android; contact@alertetcl.fr)")
                timeout { within(10) }
            }
        }
        if (resp.status != HttpStatusCode.OK) null else safeDecode { resp.body<ByteArray>() }
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) { null }

    companion object {
        val shared = WikimediaService()

        /** Quand Commons n'a aucune photo d'un modèle : où en chercher. */
        fun otherPhotosUrl(model: String): String = "https://www.google.com/search?tbm=isch&q=${"$model TCL SYTRAL".encodeURLParameter()}"
    }
}
