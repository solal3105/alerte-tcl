package com.alertetcl.shared

import com.alertetcl.shared.models.CutWindow
import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.NetworkCut
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.Passage
import com.alertetcl.shared.models.PassageTexts
import com.alertetcl.shared.models.StopInfo
import com.alertetcl.shared.models.StopNotice
import com.alertetcl.shared.models.StopSheet
import com.alertetcl.shared.models.StopSheetAnswers
import com.alertetcl.shared.models.TimetableStop
import com.alertetcl.shared.models.Vehicle
import com.alertetcl.shared.models.VehicleType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Ce que montre la fiche d'un arrêt pendant que ses quais, puis ses fiches horaires, répondent. */
class StopSheetTest {
    // Mardi 15 septembre 2026, 14:00:00 à Lyon.
    private val nowMs = 1_789_473_600_000L

    /** La C12 va de Perrache à Saxe par Guillotière, et en revient par les quais d'en face. */
    private fun timetable(direction: String, stops: List<TimetableStop>, pattern: List<Int> = stops.indices.toList()) = LineTimetable(
        line = "C12", key = "C12", dir = direction, validFrom = "2026-09-14", validTo = "2026-12-01", stops = stops, patterns = listOf(pattern)
    )
    private val toSaxe = timetable("A", listOf(TimetableStop(10, "Perrache"), TimetableStop(13, "Guillotière"), TimetableStop(14, "Saxe")))
    private val toPerrache = timetable("R", listOf(TimetableStop(24, "Saxe"), TimetableStop(23, "Guillotière"), TimetableStop(20, "Perrache")))
    private val termini = mapOf("C12|A" to "Saxe", "C12|R" to "Perrache")

    private fun guillotiere() = StopSheetAnswers("Guillotière", mapOf(13 to "C12:A", 23 to "C12:R"))
    private fun saxe() = StopSheetAnswers("Saxe", mapOf(14 to "C12:A", 24 to "C12:R"))
    private fun passage(stopId: Int, destination: String, time: String = "14:10:00") =
        Passage(stopId = stopId, ligne = "C12", direction = destination, delaipassage = "10 min", heurepassage = "2026-09-15 $time", type = "E")

    /** Tout le monde a répondu, sans aucun passage, comme la nuit. */
    private fun StopSheetAnswers.atNight(vararg stopIds: Int) = apply {
        terminiAnswered(termini)
        stopIds.forEach { quayAnswered(it, emptyList()) }
    }

    private val StopSheet.ends get() = rows.map { it.group.terminus }
    private fun StopSheet.times() = rows.associate { row -> row.group.terminus to row.group.passages.map { it.heurepassage.takeLast(8) } }

    @Test
    fun theFirstQuayWithAPassageOpensTheSheet() {
        val answers = guillotiere()
        assertEquals(StopNotice.LOADING, answers.sheet().notice)
        answers.quayAnswered(13, listOf(passage(13, "Saxe")))
        assertNull(answers.sheet().notice)
        assertEquals(listOf("Saxe"), answers.sheet().ends)
        // Les bouts de ligne ajoutent le sens où rien n'est encore annoncé
        answers.terminiAnswered(termini)
        assertEquals(listOf("Saxe", "Perrache"), answers.sheet().ends)
    }

    @Test
    fun eachLineHasOneCardAndThoseYouFollowComeFirst() {
        val answers = StopSheetAnswers("Guillotière", mapOf(13 to "C12:A,35:A", 23 to "C12:R", 31 to "D:A"))
        answers.terminiAnswered(termini + mapOf("35|A" to "Ailleurs", "D|A" to "Vénissieux"))
        listOf(13, 23, 31).forEach { answers.quayAnswered(it, emptyList()) }
        listOf("C12|A" to toSaxe, "C12|R" to toPerrache, "35|A" to null, "D|A" to null).forEach { (key, timetable) -> answers.timetableAnswered(key, timetable) }
        fun lines(vararg followed: String) = answers.sheet().lines(followed.toList()).map { it.line }
        assertEquals(listOf("D", "C12", "35"), lines())
        assertEquals(listOf("35", "D", "C12"), lines("35", "T1"))
        assertEquals(listOf("Saxe", "Perrache"), answers.sheet().lines(emptyList())[1].rows.map { it.group.terminus })
    }

    @Test
    fun aCutOfBothDirectionsIsSaidOnce() {
        val answers = guillotiere().atNight(13, 23)
        listOf("C12|A" to toSaxe, "C12|R" to toPerrache).forEach { (key, timetable) -> answers.timetableAnswered(key, timetable) }
        val line = answers.sheet().lines(emptyList()).single()
        val cut = NetworkCut(id = "cut", ligne = "C12")
        val timing = NetworkCuts.Timing(NetworkCuts.Phase.NOW, CutWindow(nowMs / 1000 - 60, null))
        val both = listOf(NetworkCuts.StopCut(cut, "C12", direction = null, timing))
        assertEquals("cut", line.cut(both)?.cut?.id)
        assertEquals(listOf(null, null), line.rows.map { line.cut(it, both) })
        val outward = listOf(NetworkCuts.StopCut(cut, "C12", direction = "A", timing))
        assertNull(line.cut(outward))
        assertEquals(listOf("cut", null), line.rows.map { line.cut(it, outward)?.cut?.id })
    }

    @Test
    fun atNightTheFirstTimetableOpensTheSheet() {
        val answers = guillotiere()
        answers.terminiAnswered(termini)
        // Lue avant que le moindre quai ait répondu, elle attend : en journée, ses horaires laisseraient aussitôt la place au direct
        answers.timetableAnswered("C12|A", toSaxe)
        assertEquals(StopNotice.LOADING, answers.sheet().notice)
        // Le quai d'en face peut tarder
        answers.quayAnswered(13, emptyList())
        assertEquals(listOf("Saxe", "Perrache"), answers.sheet().ends)
        // Tant qu'il n'a pas répondu, et sa fiche horaire non plus, rien ne dit qu'aucun passage ne vient
        fun texts() = answers.sheet().rows.map { it.noPassage }
        assertEquals(listOf(PassageTexts.NONE_PLANNED, PassageTexts.READING_TIMETABLE), texts())
        answers.timetableAnswered("C12|R", null)
        assertEquals(listOf(PassageTexts.NONE_PLANNED, PassageTexts.READING_TIMETABLE), texts())
        answers.quayAnswered(23, emptyList())
        assertEquals(listOf(PassageTexts.NONE_PLANNED, PassageTexts.NONE_ANNOUNCED), texts())
    }

    @Test
    fun aStopWithoutAnyTimetableWaitsForAllItsQuays() {
        val answers = guillotiere().atNight(13)
        listOf("C12|A", "C12|R").forEach { answers.timetableAnswered(it, null) }
        assertEquals(StopNotice.LOADING, answers.sheet().notice)
        answers.quayAnswered(23, emptyList())
        assertEquals(listOf(PassageTexts.NONE_ANNOUNCED), answers.sheet().rows.map { it.noPassage }.distinct())
    }

    @Test
    fun aQuayThatAnswersAgainLeavesTheOthersAlone() {
        val answers = guillotiere()
        answers.terminiAnswered(termini)
        answers.quayAnswered(13, listOf(passage(13, "Saxe")))
        answers.quayAnswered(23, listOf(passage(23, "Perrache", "14:12:00")))
        answers.startRefresh()
        answers.quayAnswered(13, listOf(passage(13, "Saxe", "14:22:00")))
        assertEquals(mapOf("Saxe" to listOf("14:22:00"), "Perrache" to listOf("14:12:00")), answers.sheet().times())
        // Et celui que le réseau lâche garde ses derniers passages
        answers.quayAnswered(23, null)
        assertEquals(listOf("14:12:00"), answers.sheet().times()["Perrache"])
    }

    @Test
    fun aDirectionThatOnlyArrivesHereNeverShowsUp() {
        val answers = saxe().atNight(14, 24)
        // Ni avant que sa fiche horaire soit lue, ni après
        answers.timetableAnswered("C12|R", toPerrache)
        assertEquals(listOf("Perrache"), answers.sheet().ends)
        answers.timetableAnswered("C12|A", toSaxe)
        assertEquals(listOf("Perrache"), answers.sheet().ends)
        // Pas même quand TCL y annonce une arrivée, qu'il écrit comme un départ
        answers.quayAnswered(14, listOf(passage(14, "Saxe")))
        assertEquals(listOf("Perrache"), answers.sheet().ends)
    }

    @Test
    fun aRunThatEndsHereIsNotADeparture() {
        // Des courses vers Saxe s'arrêtent à Guillotière, au milieu d'autres qui vont jusqu'au bout
        val shorter = timetable("A", toSaxe.stops).copy(patterns = listOf(listOf(0, 1, 2), listOf(0, 1)))
        val answers = StopSheetAnswers("Guillotière", mapOf(13 to "C12:A"))
        answers.terminiAnswered(termini)
        answers.quayAnswered(13, listOf(passage(13, "Guillotière", "14:04:00"), passage(13, "Saxe")))
        // Son nom la trahit déjà, avant que la fiche horaire soit lue
        assertEquals(mapOf("Saxe" to listOf("14:10:00")), answers.sheet().times())
        answers.timetableAnswered("C12|A", shorter)
        assertEquals(mapOf("Saxe" to listOf("14:10:00")), answers.sheet().times())
        // Quand toutes les courses annoncées finissent ici, les horaires prévus prennent la suite
        answers.quayAnswered(13, listOf(passage(13, "Guillotière", "14:04:00")))
        assertEquals(mapOf("Saxe" to emptyList()), answers.sheet().times())
        assertEquals(listOf(PassageTexts.NONE_PLANNED), answers.sheet().rows.map { it.noPassage })
    }

    @Test
    fun aLoopThatComesBackHereWaitsForItsTimetable() {
        // Elle finit à l'arrêt, mais elle en part aussi : seule sa fiche horaire le dit
        val answers = saxe().atNight(14, 24)
        answers.quayAnswered(14, listOf(passage(14, "Saxe")))
        answers.timetableAnswered("C12|R", toPerrache)
        assertEquals(listOf("Perrache"), answers.sheet().ends)
        answers.timetableAnswered("C12|A", timetable("A", listOf(TimetableStop(14, "Saxe"), TimetableStop(10, "Perrache")), pattern = listOf(0, 1, 0)))
        assertEquals(mapOf("Saxe" to listOf("14:10:00"), "Perrache" to emptyList()), answers.sheet().times())
        // Pareil quand la ligne n'a pas de fiche horaire : rien ne dit qu'on n'y monte pas
        answers.timetableAnswered("C12|A", null)
        assertEquals(mapOf("Saxe" to listOf("14:10:00"), "Perrache" to emptyList()), answers.sheet().times())
    }

    @Test
    fun anEmptySheetSaysWhy() {
        val arrival = StopSheetAnswers("Saxe", mapOf(14 to "C12:A")).atNight(14)
        assertEquals(StopNotice.LOADING, arrival.sheet().notice)
        arrival.timetableAnswered("C12|A", toSaxe)
        assertEquals(StopNotice.ARRIVAL_ONLY, arrival.sheet().notice)
        assertEquals(StopNotice.NONE_ANNOUNCED, StopSheetAnswers("Ailleurs", mapOf(1 to "215:A")).atNight(1).sheet().notice)
    }

    @Test
    fun withoutNetworkTheSheetSaysSo() {
        val answers = guillotiere()
        answers.terminiAnswered(termini)
        listOf(13, 23).forEach { answers.quayAnswered(it, null) }
        assertEquals(StopNotice.LOADING, answers.sheet().notice)
        answers.timetablesToAsk().forEach { answers.timetableFailed(it.key) }
        assertEquals(StopNotice.FAILED, answers.sheet().notice)
        // « Réessayer » se voit aussitôt
        answers.retry()
        assertEquals(StopNotice.LOADING, answers.sheet().notice)
        // Une fiche horaire déjà lue suffit à montrer l'arrêt, et l'autre sens dit ce qui lui manque
        listOf(13, 23).forEach { answers.quayAnswered(it, null) }
        answers.timetableAnswered("C12|A", toSaxe)
        answers.timetableFailed("C12|R")
        assertEquals(listOf(PassageTexts.NONE_PLANNED, StopNotice.FAILED.title), answers.sheet().rows.map { it.noPassage })
    }

    @Test
    fun aTimetableTheNetworkDroppedIsNotAnEmptyOne() {
        // Le quai dit que rien n'est annoncé, la fiche horaire n'est pas venue : demain, des bus passent peut-être
        val answers = guillotiere().atNight(13, 23)
        answers.timetablesToAsk().forEach { answers.timetableFailed(it.key) }
        assertEquals(StopNotice.FAILED, answers.sheet().notice)
        // On le dit jusqu'à ce qu'elle réponde, même redemandée
        answers.startRefresh()
        assertEquals(listOf("C12|A", "C12|R"), answers.timetablesToAsk().map { it.key })
        assertEquals(StopNotice.FAILED, answers.sheet().notice)
        answers.timetableAnswered("C12|A", toSaxe)
        fun texts() = answers.sheet().rows.map { it.noPassage }
        assertEquals(listOf(PassageTexts.NONE_PLANNED, StopNotice.FAILED.title), texts())
        // « Réessayer » se voit aussitôt
        answers.retry()
        assertEquals(listOf(PassageTexts.NONE_PLANNED, PassageTexts.READING_TIMETABLE), texts())
        answers.timetableAnswered("C12|R", null)
        assertEquals(listOf(PassageTexts.NONE_PLANNED, PassageTexts.NONE_ANNOUNCED), texts())
    }

    @Test
    fun theLineEndsComeBackWithTheNetwork() {
        // Ouverte sans réseau, la fiche ne sait même pas quels sens passent ici
        val answers = guillotiere()
        answers.terminiAnswered(emptyMap())
        listOf(13, 23).forEach { answers.quayAnswered(it, null) }
        assertEquals(StopNotice.FAILED, answers.sheet().notice)
        answers.retry()
        assertEquals(StopNotice.LOADING, answers.sheet().notice)
        // La nuit, les quais n'annoncent rien : tant que les bouts de ligne manquent, ce n'est pas qu'aucun passage ne vient
        answers.terminiAnswered(emptyMap())
        listOf(13, 23).forEach { answers.quayAnswered(it, emptyList()) }
        assertEquals(StopNotice.FAILED, answers.sheet().notice)
        answers.startRefresh()
        answers.terminiAnswered(termini)
        assertEquals(listOf("C12|A", "C12|R"), answers.timetablesToAsk().map { it.key })
        answers.timetableAnswered("C12|A", toSaxe)
        assertEquals(listOf("Saxe", "Perrache"), answers.sheet().ends)
        // Et une réponse incomplète n'en retire aucun
        answers.terminiAnswered(mapOf("C13|A" to "Ailleurs"))
        assertEquals(listOf("Saxe", "Perrache"), answers.sheet().ends)
    }

    @Test
    fun aTimetableIsAskedOnceThenAgainOnlyIfItNeverCame() {
        val answers = guillotiere().atNight(13, 23)
        assertEquals(listOf("C12|A", "C12|R"), answers.timetablesToAsk().map { it.key })
        assertTrue(answers.timetablesToAsk().isEmpty())
        answers.timetableAnswered("C12|A", toSaxe)
        answers.timetableFailed("C12|R")
        // Pas aussitôt : sans réseau, elle se redemanderait sans fin
        assertTrue(answers.timetablesToAsk().isEmpty())
        answers.startRefresh()
        assertEquals(listOf("C12|R"), answers.timetablesToAsk().map { it.key })
    }

    @Test
    fun aDirectionItsQuayDoesNotGiveWaitsForTheLineEnds() {
        val answers = StopSheetAnswers("Guillotière", mapOf(13 to "C12:A,C12:R"))
        answers.quayAnswered(13, listOf(passage(13, "Saxe")))
        assertTrue(answers.timetablesToAsk().isEmpty())
        answers.terminiAnswered(termini)
        assertEquals(listOf("C12|A", "C12|R"), answers.timetablesToAsk().map { it.key })
    }

    @Test
    fun aShorterRunAtATwoWayQuayJoinsItsDirection() {
        // Ni le quai ni la destination ne disent son sens : TCL annonce une course qui s'arrête à Liberté, avant Saxe
        val stops = listOf(TimetableStop(10, "Perrache"), TimetableStop(13, "Guillotière"), TimetableStop(15, "Liberté"), TimetableStop(14, "Saxe"))
        val shorter = timetable("A", stops).copy(patterns = listOf(listOf(0, 1, 2, 3), listOf(0, 1, 2)))
        val answers = StopSheetAnswers("Guillotière", mapOf(13 to "C12:A,C12:R"))
        answers.terminiAnswered(termini)
        answers.quayAnswered(13, listOf(passage(13, "Liberté", "14:04:00"), passage(13, "Saxe")))
        assertEquals(listOf("C12|A", "C12|R", "C12|liberte"), answers.timetablesToAsk().map { it.key })
        val found = LineTimetable.goingTo("Liberté", listOf(toPerrache, shorter), listOf(13), "Guillotière")
        assertEquals("A", found?.dir)
        answers.timetableAnswered("C12|liberte", found)
        assertEquals(mapOf("Saxe" to listOf("14:04:00", "14:10:00"), "Perrache" to emptyList()), answers.sheet().times())
        // À Liberté, où elle finit, la même course n'est pas un départ
        assertEquals(false, found?.leavesFor("Liberté", listOf(2)))
        // Et une destination qu'aucune fiche ne connaît ne reçoit pas les horaires d'un sens pris au hasard
        assertNull(LineTimetable.goingTo("Ailleurs", listOf(toPerrache, shorter), listOf(13), "Guillotière"))
    }

    @Test
    fun aRowShowsTheVehicleOnItsWay() {
        // Le bus a quitté Perrache, l'arrêt suivant est Guillotière
        val bus = Vehicle(
            id = "bus", latitude = 45.75, longitude = 4.83, bearing = 0.0, lineRef = "", lineName = "C12", vehicleType = VehicleType.BUS,
            destination = "Saxe", direction = "A", delay = 0, recordedAtEpoch = nowMs / 1000 - 20, knownStop = StopInfo("ActIV:StopArea:SP:10:SYTRAL")
        )
        val answers = StopSheetAnswers("Guillotière", mapOf(13 to "C12:A"))
        answers.terminiAnswered(termini)
        answers.quayAnswered(13, listOf(passage(13, "Saxe", "14:01:00")))
        answers.timetableAnswered("C12|A", toSaxe)
        fun located() = answers.sheet().rows.single().board(emptyList(), nowMs).first?.approach?.vehicle?.id
        assertNull(located())
        answers.vehiclesMoved(listOf(bus.copy(id = "autre", lineName = "C13"), bus))
        // Encore au départ de sa course, il ne dit rien ; dès qu'il l'a quitté, le passage est le sien
        assertNull(located())
        answers.vehiclesMoved(listOf(bus.copy(knownStop = StopInfo("ActIV:StopArea:SP:11:SYTRAL"))))
        answers.timetableAnswered(
            "C12|A",
            timetable("A", listOf(TimetableStop(10, "Perrache"), TimetableStop(11, "Bellecour"), TimetableStop(13, "Guillotière"), TimetableStop(14, "Saxe")))
        )
        assertEquals("bus", located())
    }
}
