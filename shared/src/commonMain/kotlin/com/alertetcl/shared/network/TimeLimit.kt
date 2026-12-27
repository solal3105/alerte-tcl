package com.alertetcl.shared.network

import io.ktor.client.plugins.HttpTimeout

/**
 * Le temps laissé à une demande : [seconds] en tout, et deux de moins pour un serveur qui se tait. C'est à ce silence que le téléphone
 * reconnaît une connexion devenue muette au fond d'un tunnel, et en ouvre une autre. Arrêtée par sa seule durée, une demande la laissait
 * passer pour bonne, et toutes les suivantes s'y perdaient.
 */
internal fun HttpTimeout.HttpTimeoutCapabilityConfiguration.within(seconds: Long) {
    requestTimeoutMillis = seconds * 1000
    socketTimeoutMillis = minOf(seconds - 2, NetworkConfiguration.HEAVY_TIMEOUT_SECONDS) * 1000
}
