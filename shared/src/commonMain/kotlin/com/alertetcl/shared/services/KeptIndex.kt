package com.alertetcl.shared.services

import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.network.SharedRequest
import com.alertetcl.shared.network.untilAnswered
import com.alertetcl.shared.platform.readLocalFile
import com.alertetcl.shared.platform.writeLocalFile
import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlinx.serialization.encodeToString

/**
 * L'index des fiches horaires : les lignes du réseau, leurs couleurs et leurs sens. Refait chaque nuit, il se redemande à chaque lancement,
 * puis au plus une fois par heure. Celui du lancement précédent, gardé sur le téléphone, sert en attendant et quand le réseau ne répond
 * pas : sans lui, une application ouverte dans le métro ne savait plus quelles lignes on suit.
 *
 * @param onNew reçoit chaque index différent du précédent, avant tous ceux qui l'attendent.
 */
internal class KeptIndex(
    private val onNew: suspend (TimetableIndex) -> Unit,
    private val read: (String) -> String? = ::readLocalFile,
    private val write: (String, String) -> Boolean = ::writeLocalFile,
    private val now: () -> Long = { Clock.System.now().epochSeconds },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val fetch: suspend () -> TimetableIndex
) {
    private val _current = MutableStateFlow<TimetableIndex?>(null)
    /** Le dernier connu, sans rien demander ; null au tout premier lancement. */
    val current: StateFlow<TimetableIndex?> = _current.asStateFlow()

    /** Protège [isOpen] et [fetchedAt]. */
    private val mutex = Mutex()
    private var isOpen = false
    /** Quand le réseau l'a donné ; 0 pour celui d'un lancement précédent. */
    private var fetchedAt = 0L

    /** Au lancement, plusieurs écrans le demandent à la fois, et la fiche d'un grand arrêt une fois par ligne et par sens. */
    private val request = SharedRequest(CoroutineScope(SupervisorJob() + dispatcher)) { fresh() ?: fetch().also { keep(it) } }

    /** Celui du réseau, sinon le dernier que le téléphone a gardé. */
    suspend fun get(): TimetableIndex {
        open()
        return try {
            fresh() ?: request.get()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            current.value ?: throw e
        }
    }

    /** Celui du réseau, redemandé jusqu'à ce qu'il réponde. */
    suspend fun await(): TimetableIndex {
        open()
        return untilAnswered { fresh() ?: request.get() }
    }

    /** Relit, une seule fois, celui du lancement précédent. */
    private suspend fun open() = mutex.withLock {
        if (isOpen) return@withLock
        isOpen = true
        withContext(dispatcher) {
            read(FILE)?.let { text ->
                runCatching { HttpClientProvider.json.decodeFromString<TimetableIndex>(text) }
                    .onFailure { AppLogger.warn("$FILE illisible, à redemander (${it.message})") }
                    .getOrNull()
            }
        }?.let { use(it) }
    }

    private suspend fun fresh(): TimetableIndex? = mutex.withLock { current.value?.takeIf { now() - fetchedAt < VALIDITY_SECONDS } }

    private suspend fun keep(index: TimetableIndex) = mutex.withLock {
        fetchedAt = now()
        if (index == current.value) return@withLock
        use(index)
        write(FILE, HttpClientProvider.json.encodeToString(index))
    }

    private suspend fun use(index: TimetableIndex) {
        onNew(index)
        _current.value = index
    }

    private companion object {
        const val FILE = "horaires-index.json"
        const val VALIDITY_SECONDS = 3600L
    }
}
