package com.alertetcl.shared

import com.alertetcl.shared.design.Film
import com.alertetcl.shared.models.DataOutage
import com.alertetcl.shared.network.ApiError
import kotlin.test.Test
import kotlin.test.assertEquals

class DataOutageTest {
    @Test
    fun atNightTheServersSleep() {
        for (hour in listOf(22, 23, 0, 5)) assertEquals(DataOutage.NIGHT, DataOutage.of("Erreur HTTP (500)", hour))
        assertEquals(Film.ASLEEP, DataOutage.NIGHT.film)
    }

    /** Dans le métro à 23 h, c'est le téléphone qui n'a pas de réseau : les serveurs ne se reposent pas. */
    @Test
    fun aPhoneWithoutNetworkBlamesNoServerWhateverTheHour() {
        val texts = listOf(ApiError.Offline.message, "La connexion Internet semble interrompue.", "The Internet connection appears to be offline.")
        for (hour in listOf(12, 23)) for (text in texts) assertEquals(DataOutage.OFFLINE, DataOutage.of(checkNotNull(text), hour))
    }

    /** Quand Grand Lyon refuse l'accès, l'incident vient de chez eux, de jour comme de nuit. */
    @Test
    fun aRefusedAccessIsNeitherANightNorASlowServer() {
        for (hour in listOf(12, 23)) assertEquals(DataOutage.REFUSED, DataOutage.of(checkNotNull(ApiError.Unauthorized.message), hour))
    }

    @Test
    fun theTransportMapSaysThatThePhoneHasNoNetwork() {
        val offline = checkNotNull(ApiError.Offline.message)
        assertEquals("Pas de connexion internet", DataOutage.badge(listOf(offline)))
        assertEquals("Pas de connexion internet", DataOutage.badge(listOf("Erreur HTTP (504)", offline)))
        assertEquals("1 source en erreur", DataOutage.badge(listOf("Erreur HTTP (504)")))
        assertEquals("2 sources en erreur", DataOutage.badge(listOf("Erreur HTTP (504)", "Erreur HTTP (504)")))
    }

    @Test
    fun byDayTheMessageSaysWhatIsWrong() {
        val silences = listOf(ApiError.NetworkError(Exception()).message, "La requête a expiré.", "Impossible de se connecter au serveur.", "The request timed out.")
        for (text in silences) assertEquals(DataOutage.SLOW, DataOutage.of(checkNotNull(text), 12))
        assertEquals(DataOutage.SLOW, DataOutage.of("Erreur HTTP (504)", 6))
        assertEquals(DataOutage.MAINTENANCE, DataOutage.of("Erreur HTTP (503)", 21))
        assertEquals(DataOutage.UNKNOWN, DataOutage.of("Erreur de décodage", 12))
        assertEquals(Film.LOST, DataOutage.UNKNOWN.film)
    }
}
