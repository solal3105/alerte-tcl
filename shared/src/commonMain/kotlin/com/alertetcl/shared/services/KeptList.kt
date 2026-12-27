package com.alertetcl.shared.services

import com.alertetcl.shared.network.untilAnswered
import com.alertetcl.shared.platform.readLocalFile
import com.alertetcl.shared.platform.writeLocalFile
import com.alertetcl.shared.util.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.Clock
import kotlin.concurrent.Volatile

/**
 * Une liste du réseau qui change rarement (tracés, arrêts), gardée sur le téléphone. Un lancement la retrouve aussitôt, même sans
 * réseau ; elle n'est redemandée que si elle a plus de deux jours, une fois l'application lancée, et la nouvelle sert à partir du
 * lancement suivant. Au bout de deux semaines, on attend la nouvelle : l'ancienne ne sert plus que si le réseau ne répond pas.
 *
 * @param file son nom dans le dossier de cache, à changer quand ce qu'on y écrit change : un téléphone garderait l'ancien deux jours.
 * @param columns ce qu'on écrit d'un élément, sur une ligne ; [item] le relit.
 * @param embedded celle que l'application apporte, pour le tout premier chargement s'il échoue.
 */
internal class KeptList<T>(
    private val file: String,
    private val columns: (T) -> List<String>,
    private val item: (List<String>) -> T,
    private val embedded: () -> List<T>? = { null },
    private val read: (String) -> String? = ::readLocalFile,
    private val write: (String, String) -> Boolean = ::writeLocalFile,
    private val now: () -> Long = { Clock.System.now().epochSeconds },
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val fetch: suspend () -> List<T>
) {
    private inner class Copy(val items: List<T>, private val fetchedAt: Long) {
        fun isOlderThan(days: Int) = now() - fetchedAt !in 0..days * SECONDS_PER_DAY
    }

    private val scope = CoroutineScope(SupervisorJob() + dispatcher)

    /** Ce que le téléphone gardait au lancement, lu une seule fois. */
    private val onDisk = scope.async(start = CoroutineStart.LAZY) { readCopy() }

    /** Un seul chargement à la fois, dont tous profitent. */
    private val mutex = Mutex()

    @Volatile
    private var copy: Copy? = null
    private var renewal: Job? = null

    /** La liste. Le tout premier lancement l'attend tant que le réseau ne répond pas. */
    suspend fun get(): List<T> = withContext(dispatcher) {
        mutex.withLock {
            val kept = copy ?: onDisk.await()
            val given = when {
                kept == null -> first()
                kept.isOlderThan(USABLE_DAYS) -> renewed() ?: kept
                else -> kept
            }
            copy = given
            if (given.isOlderThan(FRESH_DAYS)) renewLater()
            given.items
        }
    }

    /** Ce que le téléphone garde déjà, sans jamais attendre le réseau. Null au tout premier lancement, tant que la liste n'est pas arrivée. */
    suspend fun kept(): List<T>? = (copy ?: onDisk.await())?.items

    /** Le tout premier chargement : sans lui, il manque quelque chose à la carte. On le retente donc jusqu'à ce que le réseau réponde. */
    private suspend fun first(): Copy =
        embedded()?.let { renewed() ?: Copy(it, fetchedAt = 0) } ?: untilAnswered { download() }

    private fun renewLater() {
        if (renewal?.isActive == true) return
        renewal = scope.launch {
            delay(AFTER_LAUNCH_SECONDS * 1000)
            renewed()?.let { mutex.withLock { copy = it } }
        }
    }

    private suspend fun renewed(): Copy? = try {
        download()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        AppLogger.debug("$file : pas de nouvelle liste (${e.message})")
        null
    }

    private suspend fun download(): Copy {
        val items = fetch()
        // Une réponse vide est une panne : la garder effacerait la carte pour deux jours
        check(items.isNotEmpty()) { "Liste vide" }
        val time = now()
        write(file, items.joinToString("\n", prefix = "$time\n") { item -> columns(item).joinToString("\t") { it.replace(BREAK, " ") } })
        return Copy(items, time)
    }

    private fun readCopy(): Copy? = read(file)?.let { text ->
        runCatching {
            val lines = text.lineSequence().iterator()
            val fetchedAt = lines.next().toLong()
            // Un même nom revient des dizaines de fois : il n'est gardé qu'une fois
            val known = HashMap<String, String>()
            val items = lines.asSequence().map { line -> item(line.split('\t').map { known.getOrPut(it) { it } }) }.toList()
            Copy(items, fetchedAt)
        }.onFailure { AppLogger.warn("$file illisible, à redemander (${it.message})") }.getOrNull()
    }

    private companion object {
        const val SECONDS_PER_DAY = 86_400L
        const val FRESH_DAYS = 2
        const val USABLE_DAYS = 14

        /** Une liste pèse jusqu'à 22 Mo chez Grand Lyon : la lire pendant que l'application se lance la ralentirait. */
        const val AFTER_LAUNCH_SECONDS = 30L

        /** Ce qui sépare les lignes et les colonnes du fichier. */
        val BREAK = Regex("[\\t\\n]")
    }
}
