package com.alertetcl.shared.network

/**
 * Configuration réseau partagée. Le proxy Cloudflare détient les credentials
 * Grand Lyon — l'app n'envoie jamais de Authorization.
 */
object NetworkConfiguration {
    const val PROXY_BASE_URL = "https://tcl-proxy.solalgendrin.workers.dev"

    /** Timeout rapide (secondes) — alertes / véhicules. */
    const val FAST_TIMEOUT_SECONDS = 12L

    /** Timeout standard. */
    const val SHARED_TIMEOUT_SECONDS = 12L

    /** Timeout long, et le plus longtemps qu'un serveur peut se taire au milieu d'une réponse. */
    const val HEAVY_TIMEOUT_SECONDS = 18L

    /** Timeout d'une réponse de plusieurs Mo : une couche de Grand Lyon (`wholeLayer`), le modèle de prévision Vélo'v. */
    const val DOWNLOAD_TIMEOUT_SECONDS = 60L

    const val USER_AGENT = "AlerteTCL/1.0"
}
