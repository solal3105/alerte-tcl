package com.alertetcl.shared.services

import com.alertetcl.shared.platform.readLocalFile
import com.alertetcl.shared.platform.writeLocalFile
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.datetime.Clock
import kotlin.concurrent.Volatile

/**
 * Une table du réseau (un code, un nom), gardée sur le téléphone comme une [KeptList]. Le relais relit les 22 Mo de tracés de Grand Lyon
 * chaque fois qu'on la lui demande : à chaque lancement, l'application l'attendait. Vide tant que le réseau ne l'a jamais donnée, elle ne
 * retient pas ce qui en a besoin.
 */
internal class KeptTable(
    file: String,
    read: (String) -> String? = ::readLocalFile,
    write: (String, String) -> Boolean = ::writeLocalFile,
    now: () -> Long = { Clock.System.now().epochSeconds },
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    private val fetch: suspend () -> Map<String, String>
) {
    private val rows = KeptList(
        file = file,
        columns = { (code, name) -> listOf(code, name) },
        item = { (code, name) -> code to name },
        embedded = { emptyList() },
        read = read,
        write = write,
        now = now,
        dispatcher = dispatcher,
        fetch = ::download
    )

    @Volatile
    private var known = emptyMap<String, String>()

    suspend fun get(): Map<String, String> = rows.get().toMap().also { known = it }

    /** Le relais rend ce que Grand Lyon a bien voulu lui donner : une réponse incomplète ne fait oublier aucun code déjà connu. */
    private suspend fun download(): List<Pair<String, String>> = fetch().let { if (it.isEmpty()) emptyList() else (known + it).toList() }
}
