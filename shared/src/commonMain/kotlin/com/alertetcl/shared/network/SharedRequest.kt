package com.alertetcl.shared.network

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Une demande que plusieurs font parfois au même moment : une seule part, et sa réponse, ou son échec, sert à tous. Elle va au bout
 * même si celui qui l'a lancée ne l'attend plus.
 */
internal class SharedRequest<T>(
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    private val request: suspend () -> T
) {
    private val mutex = Mutex()
    private var running: Deferred<T>? = null

    suspend fun get(): T = mutex.withLock {
        running?.takeIf { it.isActive } ?: scope.async { request() }.also { running = it }
    }.await()
}
