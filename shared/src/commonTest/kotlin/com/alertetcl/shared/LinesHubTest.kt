package com.alertetcl.shared

import com.alertetcl.shared.models.AlertSeverity
import com.alertetcl.shared.models.CutEffect
import com.alertetcl.shared.models.CutStop
import com.alertetcl.shared.models.CutTrace
import com.alertetcl.shared.models.CutWindowDto
import com.alertetcl.shared.models.LineSubscriptions
import com.alertetcl.shared.models.LinesHub
import com.alertetcl.shared.models.NetworkCut
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.shared.models.StopMergingEngine
import com.alertetcl.shared.models.TCLAlert
import com.alertetcl.shared.models.TimetableDirectionSummary
import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.models.TimetableLineSummary
import com.alertetcl.shared.models.TrafficNews
import com.alertetcl.shared.models.TransitStop
import com.alertetcl.shared.models.TransportLine
import com.alertetcl.shared.models.TransportMode
import com.alertetcl.shared.util.parsePassageEpoch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** La feuille « Lignes et horaires » le mardi 1er décembre 2026 à 9 h 41 : métro C arrêté, métro D coupé ce soir. */
class LinesHubTest {
    private val now = parsePassageEpoch("2026-12-01 09:41:00")!!

    private fun cut(id: String, line: String, mode: String, start: String, end: String, whole: Boolean = false) = NetworkCut(
        id = id, ligne = line, mode = mode,
        windows = listOf(CutWindowDto(start, end)),
        effects = if (whole) listOf(CutEffect("interruption", whole = true)) else emptyList(),
        traces = listOf(CutTrace("A", bothDirections = true, lonLat = listOf(listOf(4.832, 45.757), listOf(4.842, 45.755)))),
        stops = listOf(CutStop("Bellecour", "A", 4.832, 45.757)),
        bounds = listOf(CutStop("Cordeliers", "A", 4.836, 45.763), CutStop("Guillotière", "A", 4.842, 45.755))
    )

    private val file = NetworkCutsFile(
        format = 1, genere = "2026-12-01T08:30:00Z",
        coupures = listOf(
            cut("c", "C", "metro", "2026-11-05 16:35:00", "2027-03-31 01:30:00", whole = true),
            cut("d", "D", "metro", "2026-12-01 21:20:00", "2026-12-02 01:30:00")
        )
    )

    private fun alert(id: String, line: String, mode: TransportMode, message: String) = TCLAlert(
        id = id, type = "Perturbation", cause = "", debutEpoch = now - 3600, finEpoch = null, mode = mode,
        ligneCom = line, ligneCli = line, titre = "Déviée -", message = message
    )

    private val alerts = listOf(
        alert("x", "C13", TransportMode.BUS_C, "Le bus C13 est dévié à cause d'un accident. Reprise estimée à 11 h."),
        // L'alerte du métro D court toute la journée, mais la lecture sait qu'il n'est coupé que ce soir.
        alert("d", "D", TransportMode.METRO, "En raison de travaux, la ligne D circule uniquement de Gare de Vaise à Vieux-Lyon.")
    )
    private val news = TrafficNews(alerts, readAtEpoch = now - 60)

    @Test
    fun eachLineSaysHowItRuns() {
        val c = LinesHub.state(file, news, "C", now)
        assertEquals("Métro C", c.name)
        assertEquals(NetworkCuts.Sign.STOPPED, c.sign)
        assertEquals("Ne circule pas", c.status)
        assertEquals("Ne circule pas sur toute la ligne, jusqu'au 30 mars inclus.", c.text)

        val d = LinesHub.state(file, news, "D", now)
        assertEquals(NetworkCuts.Sign.LATER, d.sign)
        assertEquals("Circule normalement", d.status)
        assertEquals("Circule normalement. Ce soir, dès 21 h 20, ne circulera pas entre Cordeliers et Guillotière.", d.text)

        val c13 = LinesHub.state(file, news, "C13", now)
        assertEquals(NetworkCuts.Sign.DISRUPTED, c13.sign)
        assertEquals("Perturbé", c13.status)
        assertEquals("D'après TCL : Le bus C13 est dévié à cause d'un accident.", c13.text)

        val t1 = LinesHub.state(file, news, "T1", now)
        assertNull(t1.sign)
        assertEquals("Circule normalement.", t1.text)
        assertEquals(mapOf("C" to NetworkCuts.Sign.STOPPED, "D" to NetworkCuts.Sign.LATER, "C13" to NetworkCuts.Sign.DISRUPTED), LinesHub.signs(file, news, now))
        // Le véhicule de la page d'une ligne : embêté sur le C et le C13, pas sur le D, qui ne sera coupé que ce soir
        assertEquals(listOf(true, false, true, false), listOf(c, d, c13, t1).map { it.isDisrupted })
    }

    @Test
    fun aStaleFileLeavesOnlyTheAlerts() {
        val stale = file.copy(genere = "2026-11-30T20:00:00Z")
        assertNull(LinesHub.state(stale, TrafficNews(emptyList(), now), "C", now).sign)
        assertEquals(NetworkCuts.Sign.DISRUPTED, LinesHub.state(stale, news, "D", now).sign)
    }

    @Test
    fun myLinesComeMostTouchedFirstAndFillTheCapsule() {
        val mine = LinesHub.myLines(file, news, listOf("T1", "D", "C13", "C"), now)
        assertEquals(listOf("C", "C13", "D", "T1"), mine.map { it.line })
        val capsule = LinesHub.capsule(mine)
        assertEquals(listOf("C", "C13", "D"), capsule.badges.map { it.line })
        assertEquals(0, capsule.more)
        assertEquals(1, LinesHub.capsule(mine + mine.first().copy(line = "B")).more)
    }

    @Test
    fun myLinesThatRunNormallyShareOneRow() {
        // Le D, coupé seulement ce soir, garde sa rangée : il a quelque chose à dire
        val mixed = LinesHub.myLinesSummary(LinesHub.myLines(file, news, listOf("T1", "D", "C13", "C", "T2"), now))
        assertEquals(listOf("C", "C13", "D"), mixed.touched.map { it.line })
        assertEquals(listOf("T1", "T2"), mixed.calm)
        assertEquals("Les autres lignes circulent normalement.", mixed.calmText)
        assertEquals("L'autre ligne circule normalement.", LinesHub.myLinesSummary(LinesHub.myLines(file, news, listOf("C", "T1"), now)).calmText)
        val calm = LinesHub.myLinesSummary(LinesHub.myLines(file, news, listOf("T2", "T1"), now))
        assertTrue(calm.touched.isEmpty())
        assertEquals(listOf("T1", "T2"), calm.calm)
        assertEquals("Toutes vos lignes circulent normalement.", calm.calmText)
        assertEquals("Votre ligne circule normalement.", LinesHub.myLinesSummary(LinesHub.myLines(file, news, listOf("T1"), now)).calmText)
        val stormy = LinesHub.myLinesSummary(LinesHub.myLines(file, news, listOf("C", "D"), now))
        assertTrue(stormy.calm.isEmpty())
        assertNull(stormy.calmText)
    }

    @Test
    fun linesHaveTheirNameInTitles() {
        assertEquals(
            listOf("Métro C", "Funiculaire F1", "Tram T1", "Trambus TB11", "Bus C13", "Bus 38", "Rhônexpress"),
            listOf("C", "F1", "T1", "TB11", "C13", "38", "RX").map { NetworkCuts.lineName(it) }
        )
    }

    private val index = TimetableIndex(
        validFrom = "2026-11-01", validTo = "2026-12-31",
        lines = listOf(
            TimetableLineSummary("C13", "C13", "trolleybus", directions = listOf(TimetableDirectionSummary("A", "Montessuy Gutenberg"), TimetableDirectionSummary("R", "Grange Blanche"))),
            TimetableLineSummary("38", "38", "bus"),
            TimetableLineSummary("C10", "C10", "bus"),
            TimetableLineSummary("C1", "C1", "trolleybus"),
            TimetableLineSummary("TB11", "TB11", "trambus"),
            TimetableLineSummary("T1", "T1", "tram"),
            TimetableLineSummary("F1", "F1", "funicular"),
            TimetableLineSummary("A", "A", "metro"),
            TimetableLineSummary("JD101", "JD101", "bus")
        )
    )

    @Test
    fun allLinesAreGroupedByFamily() {
        val sections = LinesHub.sections(index)
        assertEquals(listOf("Métro et funiculaire", "Tram", "Trambus", "Lignes C", "Bus"), sections.map { it.title })
        assertEquals(listOf("A", "F1"), sections[0].lines)
        assertEquals(listOf("C1", "C10", "C13"), sections[3].lines)
        assertEquals(listOf("38"), sections[4].lines)
        assertEquals("Montessuy Gutenberg ↔ Grange Blanche", LinesHub.termini(index.lines.first()))
    }

    @Test
    fun theSearchFindsLinesStopsAndTermini() {
        fun stop(id: Int, name: String, commune: String, vararg lines: String) =
            TransitStop(id, name, commune, latitude = 45.77, longitude = 4.83, desserte = lines.joinToString(",") { "$it:A" }, pmr = false)
        val stops = LinesHub.searchableStops(StopMergingEngine.merge(listOf(
            stop(1, "Croix-Rousse", "Lyon 4e", "C13", "C"),
            stop(2, "Croix-Rousse", "Lyon 4e", "33", "C", "JD101"),
            stop(3, "Hôpital Croix-Rousse", "Lyon 4e", "C13"),
            stop(4, "Bellecour", "Lyon 2e", "A", "D")
        )))
        val found = LinesHub.search("croix-r", index.lines, stops)
        assertEquals(listOf("Croix-Rousse", "Hôpital Croix-Rousse"), found.stops.map { it.place.nom })
        assertEquals(listOf("C", "C13", "33"), found.stops.first().place.allLines)
        assertEquals(listOf("C1", "C10", "C13"), LinesHub.search("c1", index.lines, stops).lines.map { it.line })
        assertEquals(listOf("C13"), LinesHub.search("grange", index.lines, stops).lines.map { it.line })
        assertTrue(LinesHub.search("  ", index.lines, stops).isEmpty)
        assertTrue(LinesHub.search("jd1", index.lines, stops).lines.isEmpty())
        assertEquals("Aucune ligne ni aucun arrêt ne correspond à «\u00A0Zanzibar\u00A0».", LinesHub.nothingFound(" Zanzibar "))
    }

    @Test
    fun aFoundStopIsTheWholePlace() {
        /** Un quai à tant de mètres au nord du métro de Grange Blanche. */
        fun quay(id: Int, commune: String, north: Int, services: String, name: String = "Grange Blanche") =
            TransitStop(id, name, commune, latitude = 45.7430 + north / 111_320.0, longitude = 4.8790, desserte = services, pmr = false)
        val stops = LinesHub.searchableStops(StopMergingEngine.merge(listOf(
            quay(1, "Lyon 3e", north = 0, "D:A,D:R"),
            quay(2, "Lyon 3e", north = 90, "T2:A,T5:A,C22:A"),
            // De l'autre côté de l'avenue, une autre commune
            quay(3, "Lyon 8e", north = -170, "T2:R,T5:R"),
            // Un autre réseau, sans commune
            quay(4, "", north = -60, "C203:A"),
            // Le même nom, loin de là
            quay(5, "Givors", north = -20_000, "80:A", name = "Grange blanche")
        )))
        val (place, namesake) = LinesHub.search("grange blanche", index.lines, stops).stops.map { it.place }
        assertEquals(listOf("D", "T2", "T5", "C22", "C203"), place.allLines)
        assertEquals(setOf(1, 2, 3, 4), place.stops.map { it.id }.toSet())
        assertEquals("2" to "Lyon 3e", place.id to place.commune, "le quai où passent le plus de lignes le représente")
        assertEquals(45.7430 - 35 / 111_320.0, place.latitude, 1e-9)
        assertEquals(listOf(5), namesake.stops.map { it.id })
    }

    @Test
    fun theLinePageSaysWhatRunsNow() {
        val c = LinesHub.state(file, news, "C", now)
        val d = LinesHub.state(file, news, "D", now)
        val c13 = LinesHub.state(file, news, "C13", now)
        // Le soir du métro D a son propre bloc : en haut, seulement ce qui se passe maintenant.
        assertEquals("Aucune perturbation en ce moment.", LinesHub.calmText(d))
        assertEquals(c13.text, LinesHub.calmText(c13))
        val toCuire = TimetableDirectionSummary("A", "Cuire", stops = 5)
        assertEquals("Aucun passage tant que la ligne est coupée", LinesHub.directionNote(c, toCuire))
        assertEquals("5 arrêts", LinesHub.directionNote(d, toCuire))
    }

    @Test
    fun theLinePageShowsTheAlertsNotAlreadyInABlock() {
        val later = alert("l", "C13", TransportMode.BUS_C, "Travaux.").copy(debutEpoch = now + 86_400)
        val info = alert("i", "C13", TransportMode.BUS_C, "Nouveaux horaires.").copy(type = "Information")
        val c13 = LinesHub.lineAlerts(alerts + later + info, "c13", emptySet(), now)
        assertEquals(listOf("x"), c13.ongoing.map { it.id })
        assertEquals(listOf("l"), c13.upcoming.map { it.id })
        // L'alerte du métro D est déjà dans le bloc de sa coupure du soir.
        assertTrue(LinesHub.lineAlerts(alerts, "D", setOf("d"), now).ongoing.isEmpty())
    }

    @Test
    fun withoutNewsFromTclNoLineIsSaidToRunNormally() {
        // Ouverte dans le métro, sans réseau : ni alertes ni coupures
        val nothing = TrafficNews()
        val t1 = LinesHub.state(null, nothing, "T1", now)
        assertEquals("Trafic inconnu pour l'instant", t1.status)
        assertEquals("Les informations de TCL ne sont pas arrivées.", LinesHub.calmText(t1))
        assertEquals(listOf(false, false), listOf(t1.isKnown, t1.isDisrupted))
        val mine = LinesHub.myLinesSummary(LinesHub.myLines(null, nothing, listOf("T1", "C13"), now))
        assertEquals("Trafic inconnu pour l'instant : les informations de TCL ne sont pas arrivées.", mine.calmText)
        assertEquals(false to listOf("T1", "C13"), mine.isKnown to mine.calm)

        // Les coupures sont arrivées, pas les alertes : ce qu'elles disent est vrai, le reste n'est pas su
        val some = LinesHub.myLinesSummary(LinesHub.myLines(file, nothing, listOf("T1", "D", "C"), now))
        assertEquals(listOf("C", "D"), some.touched.map { it.line })
        assertEquals("Ce soir, dès 21 h 20, ne circulera pas entre Cordeliers et Guillotière.", some.touched.last().text)
        assertEquals("Pour l'autre ligne, les informations de TCL ne sont pas arrivées.", some.calmText)

        // Lues il y a plus d'une heure : une perturbation annoncée l'est toujours, le reste n'est plus su
        val old = news.copy(readAtEpoch = now - 3_600)
        assertEquals(NetworkCuts.Sign.DISRUPTED, LinesHub.state(file, old, "C13", now).sign)
        assertEquals("Trafic inconnu pour l'instant", LinesHub.state(file, old, "T1", now).status)
    }

    @Test
    fun newsAreReadAgainAfterFiveMinutes() {
        assertTrue(TrafficNews().isOutdated(now))
        assertFalse(TrafficNews(readAtEpoch = now - 10).isOutdated(now))
        assertTrue(TrafficNews(readAtEpoch = now - 300).isOutdated(now))
    }

    @Test
    fun nothingAheadIsSaidOnlyWhenTheAppKnows() {
        val d = LinesHub.state(file, news, "D", now)
        val t1 = LinesHub.state(file, news, "T1", now)
        assertEquals("TCL n'a rien annoncé d'autre pour cette ligne.", LinesHub.nothingAhead(d, NetworkCuts.lineBlocks(file, "D", now)))
        assertEquals("TCL n'a rien annoncé pour cette ligne.", LinesHub.nothingAhead(t1, emptyList()))
        assertNull(LinesHub.nothingAhead(LinesHub.state(null, TrafficNews(), "T1", now), emptyList()))
    }

    @Test
    fun followedLinesComeFromTheBell() {
        val metroA = TransportLine.create("MA", "A", TransportMode.METRO)
        val c13 = TransportLine.create("C13", "C13", TransportMode.BUS_C)
        val subscriptions = LineSubscriptions.subscribe(LineSubscriptions.subscribe(emptyMap(), metroA), c13)
        assertEquals(listOf("A", "C13"), LinesHub.followed(subscriptions, listOf(metroA, c13, TransportLine.create("T1", "T1", TransportMode.TRAMWAY))))
    }

    @Test
    fun onlyOngoingDisruptionsMarkALine() {
        val info = alerts.first().copy(id = "i", type = "Information")
        assertNull(LinesHub.state(file, TrafficNews(listOf(info), now), "C13", now).sign)
        assertEquals(AlertSeverity.INFO, info.severity)
    }
}
