package com.alertetcl.shared

import com.alertetcl.shared.models.DataOutage
import com.alertetcl.shared.vehicle3d.MascotMood
import kotlin.test.Test
import kotlin.test.assertEquals

class DataOutageTest {
    @Test
    fun atNightTheServersSleepWhateverTheError() {
        for (hour in listOf(22, 23, 0, 5)) assertEquals(DataOutage.NIGHT, DataOutage.of("Erreur serveur (500)", hour))
        assertEquals(MascotMood.ASLEEP, DataOutage.NIGHT.mood)
    }

    @Test
    fun byDayTheMessageSaysWhatIsWrong() {
        assertEquals(DataOutage.SLOW, DataOutage.of("Request timeout has expired", 12))
        assertEquals(DataOutage.SLOW, DataOutage.of("Erreur serveur (504)", 6))
        assertEquals(DataOutage.MAINTENANCE, DataOutage.of("Erreur serveur (503)", 21))
        assertEquals(DataOutage.OFFLINE, DataOutage.of("Erreur réseau", 12))
        assertEquals(DataOutage.OFFLINE, DataOutage.of("La connexion Internet semble interrompue.", 12))
        assertEquals(DataOutage.UNKNOWN, DataOutage.of("Erreur de décodage", 12))
        assertEquals(MascotMood.LOST, DataOutage.UNKNOWN.mood)
    }
}
