package com.alertetcl.shared

import com.alertetcl.shared.models.EquipmentAdvice
import com.alertetcl.shared.models.StationLifts
import com.alertetcl.shared.models.StationNews
import com.alertetcl.shared.models.StationOutage
import com.alertetcl.shared.models.StationOutagesFile
import com.alertetcl.shared.models.StopEquipment
import com.alertetcl.shared.models.StopMergingEngine
import com.alertetcl.shared.models.TransitStop
import com.alertetcl.shared.util.parsePassageEpoch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Sur des pannes que TCL publiait le 28 décembre 2026. */
class StationNewsTest {
    private val now = at("2026-12-28 09:00:00")
    private fun at(time: String) = checkNotNull(parsePassageEpoch(time))

    private fun quay(id: Int, name: String, lines: String, place: Int, pmr: Boolean = true) =
        TransitStop(id, name, "Lyon", latitude = 45.70 + place * 0.01, longitude = 4.83, desserte = lines, pmr = pmr)

    private val stops = listOf(
        quay(46060, "Laurent Bonnevay", "A:A", 0), quay(46061, "Laurent Bonnevay", "A:R", 0),
        quay(700, "Laurent Bonnevay", "C15:A,TB11:A", 1),
        quay(46052, "Hôtel de Ville L. Pradel", "A:A", 2), quay(30156, "Hôtel de Ville L. Pradel", "C:R,C:A", 3),
        quay(46058, "Flachet - Alain Gilles", "A:A", 4),
        quay(30205, "Gorge de Loup", "D:A", 5),
        quay(900, "IUT Feyssine", "T1:A", 6), quay(901, "IUT Feyssine", "C2:A", 7),
        quay(46049, "Ampère - Victor Hugo", "A:A", 8, pmr = false),
        quay(46050, "Cordeliers", "A:A", 9)
    )
    private val merged = StopMergingEngine.merge(stops)

    private val outages = listOf(
        StationOutage("ESCALIER", "Flachet", listOf(46058, 42737), "du quai direction Vaulx-en-Velin La Soie jusqu'à la sortie cours Emile Zola", "Panne", "2027-01-15 17:30:00", "."),
        StationOutage("ASCENSEUR", "Laurent Bonnevay", listOf(46061, 46060), "du quai direction Vaulx-en-Velin La Soie, accès à la mezzanine", "Panne", "2026-12-31 17:30:00", "Pour accéder au quai :  métro A direction Perrache, changement de quai à Cusset. Pour sortir, poursuivre jusqu'à Vaulx-en-Velin , revenir direction Perrache"),
        StationOutage("ASCENSEUR", "Hôtel de Ville L. Pradel", listOf(46052, 30156, 42743), "accès Mairie Annexe", "Panne", "2026-12-28 14:30:00"),
        StationOutage("ASCENSEUR", "IUT Feyssine", emptyList(), "Liaison entre les quais", "Panne", "2027-12-29 05:30:00", "Liaison impossible"),
        StationOutage("ESCALIER", "Gorge de Loup", listOf(30205, 30206), "sortie Place Basse", "Entretien programmé", null, "."),
        StationOutage("ESCALIER", "Gorge de Loup", listOf(30205, 30206), "mezzanine sud", "Vandalisme", "2026-12-28 08:00:00", "."),
        StationOutage("ASCENSEUR", "Gorge de Loup", listOf(30205, 30206), "accès gare routière", "Panne", "2026-12-29 02:30:00", ".")
    )

    private fun news(updated: String? = "2026-12-28 08:40:00", readAt: Long = now) = StationNews(StationOutagesFile(1, updated, outages), stops, readAt)
    private fun StationNews.at(quay: Int, nowEpoch: Long = now): StopEquipment = atStop(merged.single { stop -> stop.stops.any { it.id == quay } }, nowEpoch)

    @Test
    fun aBrokenLiftSaysWhereUntilWhenAndHowToDoWithoutIt() {
        val equipment = news().at(46060)
        assertEquals("Ascenseur hors service", equipment.alert)
        assertNull(equipment.escalatorsTitle)
        assertNull(equipment.allClear)
        with(equipment.lifts.single()) {
            assertEquals("Ascenseur en panne", title)
            assertEquals("Du quai direction Vaulx-en-Velin La Soie, accès à la mezzanine", place)
            assertEquals("Retour annoncé le 31 décembre", back)
            assertEquals(
                listOf(
                    EquipmentAdvice("Pour accéder au quai", "Métro A direction Perrache, changement de quai à Cusset"),
                    EquipmentAdvice("Pour sortir", "Poursuivre jusqu'à Vaulx-en-Velin, revenir direction Perrache")
                ),
                advice
            )
        }
    }

    @Test
    fun anAdviceWrittenOtherwiseStaysWhole() {
        assertEquals(listOf(EquipmentAdvice("Message de TCL", "Liaison impossible")), news().at(900).lifts.single().advice)
        assertTrue(news().at(30205).run { lifts + escalators }.all { it.advice.isEmpty() }, "un point n'est pas un conseil")
    }

    @Test
    fun escalatorsStayApartFromLifts() {
        val equipment = news().at(30205)
        assertEquals("Ascenseur hors service", equipment.alert)
        assertEquals("Retour annoncé demain à 2 h 30", equipment.lifts.single().back)
        assertEquals("2 escaliers mécaniques hors service", equipment.escalatorsTitle)
        assertEquals(listOf("Sortie Place Basse", "Mezzanine sud"), equipment.escalators.map { it.place })
        assertTrue(equipment.escalators.all { it.title == null }, "le titre de la rangée le dit déjà")
        // Sans date, puis une heure déjà passée : elle ne s'écrit pas
        assertEquals(listOf("Aucune date de retour annoncée", null), equipment.escalators.map { it.back })
    }

    @Test
    fun aReturnTheSameDayHasItsHourAndAnotherYearIsWritten() {
        assertEquals("Retour annoncé aujourd'hui à 14 h 30", news().at(46052).lifts.single().back)
        assertEquals("Retour annoncé le 29 décembre 2027", news().at(900).lifts.single().back)
    }

    @Test
    fun aStationIsFoundByItsQuaysOrByItsNameAlongTheTram() {
        assertEquals("1 escalier mécanique hors service", news().at(46058).escalatorsTitle, "« Flachet » est « Flachet - Alain Gilles »")
        assertEquals("Ascenseur hors service", news().at(900).alert, "le tram n'a pas de quais dans la liste des stations")
        assertFalse(news().at(901).isAnythingOut, "l'arrêt de bus du même nom n'est pas la station")
        assertFalse(news().at(700).isAnythingOut, "ni celui du trambus, quand les quais de la station sont connus")
    }

    @Test
    fun nothingBrokenIsSaidOnlyWhereItIsTrueAndUseful() {
        val calm = "Aucune panne d'ascenseur signalée par TCL"
        assertEquals(StopEquipment(allClear = calm), news().at(46050))
        assertEquals(calm, news().at(46058).allClear, "un escalier mécanique en panne n'empêche pas de prendre l'ascenseur")
        assertNull(news().at(46049).allClear, "Ampère n'est pas accessible en fauteuil")
        assertNull(news().at(901).allClear, "un arrêt de rue n'a pas d'ascenseur")
        assertNull(news(updated = null).at(46050).allClear, "une liste vide peut être une panne du flux")
        assertNull(news(updated = "2026-12-28 05:00:00").at(46050).allClear, "TCL ne tient plus sa liste à jour")
    }

    @Test
    fun withoutNetworkForAnHourNothingIsKnownAnymore() {
        val old = news(readAt = now - 3600)
        assertEquals(StopEquipment(), old.at(46060))
        assertTrue(old.liftsOn("A", now).isEmpty())
        assertNotNull(news(readAt = now - 3500).at(46060).alert)
        assertTrue(news(readAt = now - 300).isOutdated(now))
        assertFalse(news(readAt = now - 299).isOutdated(now))
    }

    @Test
    fun aLineListsItsStationsWithoutLifts() {
        fun stations(line: String) = news().liftsOn(line, now).map(StationLifts::station)
        assertEquals(listOf("Hôtel de Ville L. Pradel", "Laurent Bonnevay"), stations("A"))
        assertEquals(listOf("Hôtel de Ville L. Pradel"), stations("C"), "une station de correspondance est sur ses deux lignes")
        assertEquals(listOf("IUT Feyssine"), stations("T1"))
        assertTrue(stations("B").isEmpty())
    }

    @Test
    fun aStationOfALineSaysItsReturnOnce() {
        with(news().liftsOn("A", now).last()) {
            assertEquals("Retour annoncé le 31 décembre", note)
            assertNull(notices.single().back)
            assertNull(notices.single().title)
        }
        val twice = StationNews(StationOutagesFile(1, null, outages + outages[1]), stops, now).liftsOn("A", now).last()
        assertEquals("2 ascenseurs", twice.note)
        assertEquals(listOf<String?>("Retour annoncé le 31 décembre", "Retour annoncé le 31 décembre"), twice.notices.map { it.back })
    }
}
