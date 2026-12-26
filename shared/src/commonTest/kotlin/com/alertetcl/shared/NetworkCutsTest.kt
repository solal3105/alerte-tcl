package com.alertetcl.shared

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.LinePath
import com.alertetcl.shared.geo.fastDistance2D
import com.alertetcl.shared.models.AlertIdentity
import com.alertetcl.shared.models.CutWindow
import com.alertetcl.shared.models.CutWindowDto
import com.alertetcl.shared.models.LineTimetable
import com.alertetcl.shared.models.NetworkCuts
import com.alertetcl.shared.models.NetworkCutsFile
import com.alertetcl.shared.models.NetworkLine
import com.alertetcl.shared.models.PassageGroup
import com.alertetcl.shared.models.StopBoard
import com.alertetcl.shared.models.TimetableStop
import com.alertetcl.shared.models.TimetableTrip
import com.alertetcl.shared.models.TimetableTrips
import com.alertetcl.shared.network.HttpClientProvider
import com.alertetcl.shared.util.parsePassageEpoch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Coupures du dimanche 22 novembre 2026 à 11 h 22 (métro B arrêté le matin, D et T3 coupés lundi
 * soir, La Soie fermée vers Meyzieu, 36 et 38 limités), telles que coupures/construire.mjs les publie.
 */
class NetworkCutsTest {
    private val file: NetworkCutsFile = HttpClientProvider.json.decodeFromString(FIXTURE)
    private fun at(paris: String): Long = parsePassageEpoch(paris)!!
    private val sunday = at("2026-11-22 11:22:09")
    private val mondayEvening = at("2026-11-23 21:00:00")
    /** Le même fichier, relu lundi soir : il n'est pas périmé. */
    private val mondayFile = file.copy(genere = "2026-11-23T19:58:00Z")

    @Test
    fun theMapDrawsOnlyWhatIsCutRightNow() {
        // Dimanche midi : le métro B arrêté, le 38 limité. Pas La Soie (arrêt seul, heures inconnues), ni D et T3 (lundi soir).
        assertEquals(setOf("B", "38"), NetworkCuts.mapCuts(file, sunday).map { it.line }.toSet())
        // Lundi à 21 h : T3 vient de s'arrêter, D ne s'arrête qu'à 21 h 20.
        assertEquals(setOf("T3", "38", "36"), NetworkCuts.mapCuts(mondayFile, mondayEvening).map { it.line }.toSet())
        assertTrue(NetworkCuts.mapCuts(mondayFile, at("2026-11-23 21:30:00")).any { it.line == "D" })
        // « Voir sur la carte » montre une coupure annoncée comme elle sera.
        assertEquals("D", NetworkCuts.previewCut(file.coupures.first { it.ligne == "D" }, sunday)?.line)
    }

    @Test
    fun aStaleFileShowsNothing() {
        assertTrue(NetworkCuts.mapCuts(file, mondayEvening).isEmpty())
        assertTrue(NetworkCuts.upcomingDays(file, emptyList(), mondayEvening).isEmpty())
    }

    @Test
    fun aWholeLineIsDottedEndToEnd() {
        val b = NetworkCuts.mapCuts(file, sunday).single { it.line == "B" }
        assertTrue(b.wholeLine)
        val route = listOf(LatLng(45.7004, 4.80517), LatLng(45.75863, 4.84657), LatLng(45.77044, 4.86318))
        assertEquals(listOf(NetworkCuts.RoutePiece(route, cut = true)), NetworkCuts.routePieces(route, listOf(b)))
        assertEquals(listOf(NetworkCuts.RoutePiece(route, cut = false)), NetworkCuts.routePieces(route, emptyList()))
    }

    @Test
    fun theWayBackOnTheSameTrackIsDottedOnce() {
        val b = NetworkCuts.mapCuts(file, sunday).single { it.line == "B" }
        val there = listOf(LatLng(45.75, 4.80), LatLng(45.75, 4.81))
        // Le retour, parcouru à l'envers à quelques mètres : ses points tomberaient entre ceux de l'aller.
        val back = listOf(LatLng(45.75005, 4.81), LatLng(45.75005, 4.80))
        assertEquals(listOf(listOf(NetworkCuts.RoutePiece(there, cut = true)), emptyList()), NetworkCuts.linePieces(listOf(there, back), listOf(b)))
        // Un retour qui s'écarte garde ses pointillés là où il passe ailleurs.
        val detour = listOf(LatLng(45.75005, 4.81), LatLng(45.755, 4.805), LatLng(45.75005, 4.80))
        val pieces = NetworkCuts.linePieces(listOf(there, detour), listOf(b)).last()
        assertTrue(pieces.isNotEmpty() && pieces.all { it.cut })
        assertTrue(pieces.flatMap { it.points }.any { it.latitude > 45.754 })
        // Sans coupure, chaque tracé reste entier.
        assertEquals(listOf(listOf(NetworkCuts.RoutePiece(there, cut = false)), listOf(NetworkCuts.RoutePiece(back, cut = false))),
            NetworkCuts.linePieces(listOf(there, back), emptyList()))
    }

    @Test
    fun aLineIsDrawnWithSolidAndDottedPaths() {
        val b = NetworkCuts.mapCuts(file, sunday).single { it.line == "B" }
        val there = LinePath.of(listOf(LatLng(45.75, 4.80), LatLng(45.75, 4.81)))
        val back = LinePath.of(listOf(LatLng(45.75005, 4.81), LatLng(45.75005, 4.80)))
        val line = NetworkLine("B", isTram = false, listOf(there, back))
        val whole = NetworkCuts.drawnLine(line, emptyList())
        assertEquals(line.paths, whole.solid)
        assertTrue(whole.dotted.isEmpty())
        // Arrêtée : l'aller et le retour se superposent, un seul porte les pointillés.
        val stopped = NetworkCuts.drawnLine(line, listOf(b))
        assertTrue(stopped.solid.isEmpty())
        assertEquals(listOf(there.points), stopped.dotted.map { it.points })
    }

    @Test
    fun aSectionIsDottedOnlyWhereItIsCut() {
        val d = NetworkCuts.mapCuts(mondayFile, at("2026-11-23 21:30:00")).single { it.line == "D" }
        assertTrue(!d.wholeLine)
        // De Gare de Vaise à Saxe - Gambetta la ligne roule, de Saxe - Gambetta à Gare de Vénissieux elle est coupée.
        val vaise = LatLng(45.7745, 4.8047)
        val saxe = LatLng(45.75397, 4.84719)
        val route = listOf(vaise, saxe, LatLng(45.73698, 4.88809), LatLng(45.72187, 4.88683), LatLng(45.70564, 4.888))
        val pieces = NetworkCuts.routePieces(route, listOf(d))
        assertEquals(listOf(false, true), pieces.map { it.cut })
        assertEquals(vaise, pieces.first().points.first())
        assertTrue(fastDistance2D(pieces.first().points.last(), saxe) < 40.0, "${pieces.first().points.last()}")
        assertEquals(pieces.first().points.last(), pieces.last().points.first())
    }

    @Test
    fun aSectionCutInEachDirectionIsDottedAndOneDirectionAloneIsNot() {
        // 38 : un tronçon par sens, qui se séparent dans la boucle de Caluire : la boucle est coupée en entier.
        val bus = NetworkCuts.mapCuts(file, sunday).single { it.line == "38" }
        for (trace in bus.cut.traces) assertEquals(listOf(true), NetworkCuts.routePieces(trace.points, listOf(bus)).map { it.cut })
        // Coupé dans un seul sens : la ligne y passe encore, dans l'autre.
        val oneWay = bus.cut.copy(id = "38 vers Cuire", traces = bus.cut.traces.filter { it.direction == "A" })
        assertTrue(NetworkCuts.mapCuts(file.copy(coupures = listOf(oneWay)), sunday).isEmpty())
        val route = oneWay.traces.single().points
        assertEquals(listOf(false), NetworkCuts.routePieces(route, listOf(NetworkCuts.MapCut(oneWay))).map { it.cut })
    }

    @Test
    fun aCrossingIsNotACut() {
        val d = NetworkCuts.mapCuts(mondayFile, at("2026-11-23 21:30:00")).single { it.line == "D" }
        // Un tracé qui croise le tronçon coupé près de Laennec, sans le suivre.
        val route = listOf(LatLng(45.7300, 4.8800), LatLng(45.7440, 4.8950))
        assertEquals(listOf(false), NetworkCuts.routePieces(route, listOf(d)).map { it.cut })
    }

    @Test
    fun stopsAloneUnknownHoursAndUnplacedAlertsDrawNothing() {
        val soie = file.coupures.first { it.ligne == "T3" && it.traces.isEmpty() }
        val unplaced = file.coupures.first { it.ligne == "B" }.copy(
            id = "C5|C5|Sans service|2026-11-22 04:30:00|00000000", ligne = "C5", mode = "bus",
            effects = emptyList(), traces = emptyList(), stops = emptyList(), bounds = emptyList()
        )
        val stopsOnly = file.coupures.first { it.ligne == "38" }.copy(id = "38bis", partialTimes = false, traces = emptyList())
        val drawn = NetworkCuts.mapCuts(file.copy(coupures = file.coupures + stopsOnly, nonPlacees = listOf(unplaced)), sunday)
        assertTrue(drawn.none { it.cut.id == soie.id || it.cut.id == "38bis" || it.line == "C5" })
    }

    @Test
    fun eachCutSaysWhatItDoesToItsLine() {
        val b = file.coupures.first { it.ligne == "B" }
        assertEquals("Ne circule pas sur toute la ligne, jusqu'à 13 h.", NetworkCuts.cutSentence(b, sunday))
        assertTrue(NetworkCuts.cutSentence(file.coupures.first { it.ligne == "38" }, sunday).endsWith(", jusqu'au 27 novembre inclus."))
        val d = file.coupures.first { it.ligne == "D" }
        assertEquals("Ce soir, dès 21 h 20, ne circulera pas de Saxe - Gambetta à Gare de Vénissieux.", NetworkCuts.cutSentence(d, mondayEvening))
    }

    @Test
    fun theLineSheetSaysWhatDoesNotRunAndUntilWhen() {
        val b = NetworkCuts.lineBlocks(file, "B", sunday).single()
        assertEquals("Le métro B ne circule pas sur toute la ligne.", b.headline)
        assertEquals("Jusqu'à 13 h.", b.detail)
        assertEquals("Ne circule pas", b.status)
        assertEquals(NetworkCuts.Sign.STOPPED, b.sign)

        val d = NetworkCuts.lineBlocks(file, "D", sunday).single()
        assertEquals("Lundi 23 et mardi 24 novembre, dès 21 h 20, le métro D ne circulera pas de Saxe - Gambetta à Gare de Vénissieux.", d.headline)
        assertEquals("Lundi 23 et mardi 24 novembre, dès 21 h 20", NetworkCuts.previewTitle(d.cut, sunday))
        assertEquals("En ce moment, il circule sur toute la ligne.", d.detail)
        assertNull(d.status)
        assertEquals(listOf("Gare de Vaise-GCollomb", "Saxe - Gambetta", "Garibaldi", "Gare de Vénissieux"), d.diagram.map { it.name })
        assertEquals(listOf(false, false, true, true), d.diagram.map { it.cut })

        val tonight = NetworkCuts.lineBlocks(mondayFile, "D", mondayEvening).single()
        assertTrue(tonight.headline.startsWith("Ce soir, dès 21 h 20, le métro D ne circulera pas"), tonight.headline)
    }

    @Test
    fun conflictingDatesAreFlaggedInTheSheet() {
        val evening = NetworkCuts.lineBlocks(mondayFile, "T3", mondayEvening).first { it.cut.wholeLine }
        assertEquals("Le tram T3 ne circule pas sur toute la ligne.", evening.headline)
        assertTrue(evening.note != null)
    }

    @Test
    fun announcedCutsComeDayByDayWithFollowedLinesFirst() {
        val days = NetworkCuts.upcomingDays(file, listOf("D"), sunday)
        assertEquals(listOf("Demain", "Mardi 24"), days.take(2).map { it.label })
        assertEquals("Lundi 23 novembre", days[0].title)
        val monday = days[0].cards
        // Les lignes suivies d'abord, puis dans l'ordre où elles commencent : le 36 au matin, le T3 le soir.
        assertEquals(listOf(listOf("D"), listOf("36"), listOf("T3")), monday.map { it.lines })
        assertTrue(monday[0].mine && days[0].mine)
        assertEquals("Dès 21 h 20", monday[0].time)
        assertEquals("Travaux de modernisation.", monday[0].cause)
        assertEquals("Le métro D ne circulera pas de Saxe - Gambetta à Gare de Vénissieux.", monday[0].detail)
        assertEquals("Du lundi 23 novembre au dimanche 13 décembre inclus", monday[1].time)
        assertEquals("Dès 20 h 30", monday[2].time)
        // Une coupure de trois semaines paraît chaque jour, jusqu'au bout de la page (le samedi 12 décembre).
        assertEquals(20, days.size)
        assertEquals(listOf("36"), days.last().cards.single().lines)
        assertEquals("Demain et les jours suivants, dont 1 sur vos lignes", NetworkCuts.upcomingSummary(days))
        assertNull(NetworkCuts.upcomingSummary(emptyList()))
    }

    @Test
    fun linesOfOneEventShareOneCard() {
        val d = file.coupures.first { it.ligne == "D" }
        val manif = "Les arrêts de Bellecour à Guillotière ne seront plus desservis. Une manifestation aura lieu à Lyon 3eme et 7eme."
        val window = listOf(CutWindowDto("2026-11-24 09:00:00", "2026-11-24 20:00:00"))
        val c12 = d.copy(id = "c12", ligne = "C12", mode = "bus", message = manif.replace("3eme et 7eme", "3ème et 7ème"), windows = window)
        val c9 = d.copy(id = "c9", ligne = "C9", mode = "bus", message = manif, windows = window)
        val card = NetworkCuts.upcomingDays(file.copy(coupures = listOf(c12, c9)), emptyList(), sunday).single().cards.single()
        assertEquals(listOf("C9", "C12"), card.lines)
        assertEquals("De 9 h à 20 h", card.time)
        assertTrue(card.cause!!.startsWith("Une manifestation aura lieu à Lyon 3"), card.cause)
        assertNull(card.detail)
    }

    @Test
    fun theCauseIsTheSentenceWhereTclSaysWhy() {
        val d = file.coupures.first { it.ligne == "D" }
        assertEquals("Travaux de modernisation.", NetworkCuts.cause(d))
        assertEquals(
            "Des travaux sont en cours rue Baraban à Lyon 3ème.",
            NetworkCuts.cause(d.copy(message = "Les arrêts de Charmettes à Paul Bert - Turbil ne sont plus desservis. Des travaux sont en cours rue Baraban à Lyon 3ème.."))
        )
        assertNull(NetworkCuts.cause(d.copy(message = "L'arrêt St Fons Sembat n'est plus desservi. L'arrêt est supprimé de la ligne.")))
    }

    @Test
    fun aStopKnowsWhichOfItsLinesNoLongerStop() {
        val jeanMace = LatLng(45.74618, 4.84241)
        val cuts = NetworkCuts.stopCuts(file, "Jean Macé", jeanMace, listOf("B", "T2"), sunday)
        assertEquals(listOf("B"), cuts.map { it.line })
        assertEquals(NetworkCuts.StopMark.SOME_LINES, NetworkCuts.stopMark(cuts, listOf("B", "T2")))
        assertEquals(NetworkCuts.StopMark.ALL_LINES, NetworkCuts.stopMark(cuts, listOf("B")))
        assertEquals("Le métro B ne passe pas ici, jusqu'à 13 h.", NetworkCuts.stopNotice(cuts.single(), sunday))

        val soie = NetworkCuts.stopCuts(file, "Vaulx-en-Velin La Soie", LatLng(45.76125, 4.92278), listOf("T3"), sunday).single()
        assertEquals("A", soie.direction)
        assertTrue(soie.appliesTo("A") && !soie.appliesTo("R"))

        val garibaldi = NetworkCuts.stopCuts(mondayFile, "Garibaldi", LatLng(45.75143, 4.85421), listOf("D"), mondayEvening).single()
        assertEquals(NetworkCuts.Phase.LATER_TODAY, garibaldi.timing.phase)
        assertNull(garibaldi.direction)
        assertEquals(listOf(CutWindow(at("2026-11-23 21:20:00"), at("2026-11-24 01:30:00"))), NetworkCuts.windowsAt(listOf(garibaldi), "D", "R"))
    }

    @Test
    fun theStopKeepsTripsThatLeftBeforeTheCut() {
        // D sens A : départ de Gare de Vaise (0), passage à Garibaldi (1) 13 minutes plus tard.
        val timetable = LineTimetable(
            line = "D", key = "D", dir = "A", validFrom = "2026-11-01", validTo = "2026-12-31",
            stops = listOf(TimetableStop(1, "Gare de Vaise"), TimetableStop(2, "Garibaldi"), TimetableStop(3, "Gare de Vénissieux")),
            patterns = listOf(listOf(0, 1, 2)),
            services = listOf((0..60).toList()),
            trips = TimetableTrips(listOf(1270, 1278, 1286, 1294).map { TimetableTrip(p = 0, s = 0, t = intArrayOf(it, it + 13, it + 25)) })
        )
        val window = listOf(CutWindow(at("2026-11-23 21:20:00"), at("2026-11-24 01:30:00")))
        val group = PassageGroup("D", "A", "Gare de Vénissieux", 2, emptyList())
        val board = StopBoard.board(group, emptyList(), timetable, listOf(1), at("2026-11-23 21:20:00") * 1000, window)
        // Courses parties à 21:10 et 21:18 : elles passent à 21:23 et 21:31 ; celles de 21:26 et 21:34 n'ont pas lieu.
        assertEquals(1283, board.first?.scheduledMinutes)
        assertEquals(1291, board.lastDeparture?.scheduledMinutes)
        assertTrue(board.following.isEmpty())
    }

    @Test
    fun anUnplacedAlertIsOnlyInTheLinePage() {
        val unplaced = file.coupures.first { it.ligne == "B" }.copy(
            id = "C5|C5|Sans service|2026-11-22 04:30:00|00000000", ligne = "C5", mode = "bus",
            effects = emptyList(), traces = emptyList(), stops = emptyList(), bounds = emptyList()
        )
        val withUnplaced = file.copy(nonPlacees = listOf(unplaced))
        assertTrue(NetworkCuts.mapCuts(withUnplaced, sunday).none { it.line == "C5" })
        // Aucun arrêt marqué ni horaire retiré : on ne sait pas où la ligne est coupée.
        assertTrue(NetworkCuts.stopCuts(withUnplaced, "Cordeliers", LatLng(45.7633, 4.8359), listOf("C5"), sunday).isEmpty())
        val block = NetworkCuts.lineBlocks(withUnplaced, "C5", sunday).single()
        assertEquals("Le bus C5 ne circule pas partout.", block.headline)
        assertEquals(NetworkCuts.Sign.DISRUPTED, block.sign)
        assertEquals("Perturbé", block.status)
        assertTrue(block.diagram.isEmpty())
    }

    @Test
    fun cutsCarryTheIdentityOfTheirAlert() {
        // Même valeur dans coupures/test/coupures.test.mjs.
        assertEquals("D|D|Titre|2026-11-23 21:20:00|c4c01b3c", AlertIdentity.of("D", "D", "Titre", "2026-11-23 21:20:00", "Métro D ne circule pas."))
    }

    private companion object {
        const val FIXTURE = """{"format":1,"genere":"2026-11-22T10:22:09.000Z","coupures":[{"id":"T3|T3|Station Vaulx-en-Velin La Soie non desservie|2026-11-16 04:30:00|a0df526f","ligne":"T3","mode":"tram","couleur":"#00A3A6","titre":"Station Vaulx-en-Velin La Soie non desservie","message":"Du 16 au 25 novembre, La station Vaulx-en-Velin La Soie n'es","debut":"2026-11-16 04:30:00","fin":"2026-11-26 01:30:00","fenetres":[{"debut":"2026-11-16 04:30:00","fin":"2026-11-26 01:30:00"}],"horairesPartiels":true,"datesContradictoires":false,"gravite":"SIGNIFICANT_DELAYS","destinations":{"A":"Meyzieu les Panettes","R":"Gare Part-Dieu"},"effets":[{"effet":"arret-non-desservi","sens":"A","de":"Vaulx-en-Velin La Soie"}],"traits":[],"arrets":[{"nom":"Vaulx-en-Velin La Soie","sens":"A","lon":4.92278,"lat":45.76125,"dansTroncon":false}],"bornes":[]},{"id":"38|38|Terminus Cuire -  23/08 au 27/11|2026-08-24 04:30:00|df38f5f0","ligne":"38","mode":"bus","couleur":"#83C491","titre":"Terminus Cuire -  23/08 au 27/11","message":"Les arrêts de Dépôt de Cuire à Caluire - Pl. Bascule ne sont","debut":"2026-08-24 04:30:00","fin":"2026-11-28 02:30:00","fenetres":[{"debut":"2026-08-24 04:30:00","fin":"2026-11-28 02:30:00"}],"horairesPartiels":false,"datesContradictoires":false,"gravite":"SIGNIFICANT_DELAYS","destinations":{"R":"Gare Part-Dieu V.Merle","A":"Caluire - Pl. Bascule"},"effets":[{"effet":"limitation","sens":"R","depart":"Cuire","origine":"Caluire - Pl. Bascule"},{"effet":"limitation","sens":"A","terminus":"Cuire"}],"traits":[{"sens":"R","deuxSens":false,"points":[[4.8513,45.80196],[4.84995,45.7986],[4.84069,45.7949],[4.83366,45.78601]]},{"sens":"A","deuxSens":false,"points":[[4.83358,45.78588],[4.84069,45.7949],[4.84865,45.8006],[4.85129,45.80214]]}],"arrets":[{"nom":"Dépôt de Cuire","sens":"R","lon":4.83513,"lat":45.78899,"dansTroncon":true},{"nom":"Caluire - Pl. Bascule","sens":"R","lon":4.8513,"lat":45.80205,"dansTroncon":true},{"nom":"Caluire Centre","sens":"R","lon":4.84816,"lat":45.79904,"dansTroncon":true},{"nom":"Caluire H. de V. Radiant","sens":"R","lon":4.84342,"lat":45.79715,"dansTroncon":true},{"nom":"Jamen Grand","sens":"R","lon":4.8408,"lat":45.79504,"dansTroncon":true},{"nom":"Stade Henri Cochet","sens":"R","lon":4.83868,"lat":45.79279,"dansTroncon":true},{"nom":"Caluire Centre","sens":"A","lon":4.84762,"lat":45.7998,"dansTroncon":true}],"bornes":[{"nom":"Cuire","sens":"R","lon":4.83357,"lat":45.78595}]},{"id":"36|36|Déviée deux sens -|2026-11-23 04:30:00|e1308715","ligne":"36","mode":"bus","couleur":"#6E8997","titre":"Déviée deux sens -","message":"En direction de St-Genis-Laval Hôp. Sud, l'arrêt Jean Macé n","debut":"2026-11-23 04:30:00","fin":"2026-12-14 01:30:00","fenetres":[{"debut":"2026-11-23 04:30:00","fin":"2026-12-14 01:30:00"}],"horairesPartiels":false,"datesContradictoires":false,"gravite":"SIGNIFICANT_DELAYS","destinations":{"R":"Gare Part-Dieu V.Merle","A":"St-Genis-Laval Hôp. Sud"},"effets":[{"effet":"limitation","sens":"R","terminus":"Place Jean Jaurès","auLieuDe":"Jean Macé"},{"effet":"limitation","sens":"A","depart":"Lortet","origine":"Jean Macé"}],"traits":[{"sens":"R","deuxSens":false,"points":[[4.83786,45.73846],[4.83786,45.73846],[4.84216,45.74568],[4.84216,45.74568]]},{"sens":"A","deuxSens":false,"points":[[4.84204,45.74549],[4.84204,45.74549],[4.8401,45.74222],[4.8401,45.74222]]}],"arrets":[{"nom":"Lortet","sens":"R","lon":4.84025,"lat":45.74243,"dansTroncon":true},{"nom":"Jean Macé","sens":"R","lon":4.84205,"lat":45.74559,"dansTroncon":true}],"bornes":[{"nom":"Place Jean Jaurès","sens":"R","lon":4.83793,"lat":45.73853},{"nom":"Lortet","sens":"A","lon":4.84025,"lat":45.74243}]},{"id":"T3|T3|Le 9, 10, 25 et 27 novembre 2026|2026-11-23 20:30:00|379d5705","ligne":"T3","mode":"tram","couleur":"#00A3A6","titre":"Le 9, 10, 25 et 27 novembre 2026","message":"La ligne T3 ne circule pas, en soirée à partir de 20h30. Nou","debut":"2026-11-23 20:30:00","fin":"2026-11-24 01:30:00","fenetres":[{"debut":"2026-11-23 20:30:00","fin":"2026-11-24 01:30:00"}],"horairesPartiels":false,"datesContradictoires":true,"gravite":"SIGNIFICANT_DELAYS","destinations":{"A":"Meyzieu les Panettes","R":"Gare Part-Dieu"},"effets":[{"effet":"interruption","sens":"A","toute":true},{"effet":"interruption","sens":"R","toute":true}],"traits":[{"sens":"A","deuxSens":false,"points":[[4.86192,45.76049],[4.88719,45.75524],[4.97163,45.77704],[5.03526,45.76609]]},{"sens":"R","deuxSens":false,"points":[[5.03527,45.76615],[4.96913,45.77747],[4.8856,45.75482],[4.862,45.76127]]}],"arrets":[{"nom":"Gare Part-Dieu Villette","sens":"A","lon":4.86188,"lat":45.76022,"dansTroncon":true},{"nom":"Dauphiné -Lacassagne","sens":"A","lon":4.86883,"lat":45.75293,"dansTroncon":true},{"nom":"Reconnaissance - Balzac","sens":"A","lon":4.88511,"lat":45.75454,"dansTroncon":true},{"nom":"Gare de Villeurbanne","sens":"A","lon":4.89211,"lat":45.75591,"dansTroncon":true},{"nom":"Bel Air - Les Brosses","sens":"A","lon":4.91046,"lat":45.75843,"dansTroncon":true},{"nom":"Vaulx-en-Velin La Soie","sens":"A","lon":4.92278,"lat":45.76125,"dansTroncon":true},{"nom":"Décines Roosevelt","sens":"A","lon":4.93841,"lat":45.76519,"dansTroncon":true},{"nom":"Décines Centre","sens":"A","lon":4.9559,"lat":45.77184,"dansTroncon":true},{"nom":"Décines Grand Large","sens":"A","lon":4.97597,"lat":45.77473,"dansTroncon":true},{"nom":"Meyzieu Gare","sens":"A","lon":4.99892,"lat":45.77166,"dansTroncon":true},{"nom":"Meyzieu Lycée Beltrame","sens":"A","lon":5.01419,"lat":45.76981,"dansTroncon":true},{"nom":"Meyzieu Z.i.","sens":"A","lon":5.03158,"lat":45.76765,"dansTroncon":true},{"nom":"Meyzieu les Panettes","sens":"A","lon":5.03497,"lat":45.76614,"dansTroncon":true},{"nom":"Gare Part-Dieu Villette","sens":"R","lon":4.86197,"lat":45.76104,"dansTroncon":true}],"bornes":[]},{"id":"D|D|Travaux modernisation ligne D - Du 05/10 au 24/11|2026-10-05 21:20:00|ac8fcc8c","ligne":"D","mode":"metro","couleur":"#009E3D","titre":"Travaux modernisation ligne D - Du 05/10 au 24/11","message":"En raison de travaux de modernisation, du 5 octobre au 24 no","debut":"2026-10-05 21:20:00","fin":"2026-11-25 01:30:00","fenetres":[{"debut":"2026-11-23 21:20:00","fin":"2026-11-24 01:30:00"},{"debut":"2026-11-24 21:20:00","fin":"2026-11-25 01:30:00"}],"horairesPartiels":false,"datesContradictoires":false,"gravite":"SIGNIFICANT_DELAYS","destinations":{"A":"Gare de Vénissieux","R":"Gare de Vaise-GCollomb"},"effets":[{"effet":"partiel","sens":"A","de":"Gare de Vaise-G.Collomb","a":"Saxe - Gambetta"},{"effet":"partiel","sens":"R","de":"Saxe - Gambetta","a":"Gare de Vaise-G.Collomb"}],"traits":[{"sens":"A","deuxSens":true,"points":[[4.84719,45.75397],[4.88809,45.73698],[4.88683,45.72187],[4.888,45.70564]]}],"arrets":[{"nom":"Garibaldi","sens":"A","lon":4.85421,"lat":45.75143,"dansTroncon":true},{"nom":"Sans Souci","sens":"A","lon":4.86482,"lat":45.74777,"dansTroncon":true},{"nom":"Monplaisir Lumière","sens":"A","lon":4.87183,"lat":45.74536,"dansTroncon":true},{"nom":"Grange Blanche","sens":"A","lon":4.87895,"lat":45.74289,"dansTroncon":true},{"nom":"Laennec","sens":"A","lon":4.8863,"lat":45.73869,"dansTroncon":true},{"nom":"Mermoz - Pinel","sens":"A","lon":4.88725,"lat":45.73048,"dansTroncon":true},{"nom":"Parilly","sens":"A","lon":4.88745,"lat":45.71976,"dansTroncon":true},{"nom":"Gare de Vénissieux","sens":"A","lon":4.88802,"lat":45.70559,"dansTroncon":true}],"bornes":[{"nom":"Saxe - Gambetta","sens":"A","lon":4.84713,"lat":45.75385}]},{"id":"B|B|Ne circule pas - le 22/11 jusqu'à 12h environ|2026-11-22 04:30:00|28fc7aa7","ligne":"B","mode":"metro","couleur":"#0075BF","titre":"Ne circule pas - le 22/11 jusqu'à 12h environ","message":"Dans le cadre d'essais d'augmentation de la capacité et du c","debut":"2026-11-22 04:30:00","fin":"2026-11-22 13:00:00","fenetres":[{"debut":"2026-11-22 04:30:00","fin":"2026-11-22 13:00:00"}],"horairesPartiels":false,"datesContradictoires":false,"gravite":"NO_SERVICE","destinations":{"R":"Charpennes Charles Hernu .","A":"St-Genis-Laval Hôp. Sud"},"effets":[{"effet":"interruption","sens":"R","toute":true},{"effet":"interruption","sens":"A","toute":true}],"traits":[{"sens":"R","deuxSens":true,"points":[[4.80517,45.7004],[4.82008,45.71749],[4.84657,45.75863],[4.86318,45.77044]]}],"arrets":[{"nom":"St-Genis-Laval Hôp. Sud","sens":"R","lon":4.80467,"lat":45.70121,"dansTroncon":true},{"nom":"Oullins Centre","sens":"R","lon":4.80541,"lat":45.71436,"dansTroncon":true},{"nom":"Gare d'Oullins","sens":"R","lon":4.81451,"lat":45.71669,"dansTroncon":true},{"nom":"Stade de Gerland Le LOU","sens":"R","lon":4.83127,"lat":45.7274,"dansTroncon":true},{"nom":"Debourg","sens":"R","lon":4.83397,"lat":45.73195,"dansTroncon":true},{"nom":"Place Jean Jaurès","sens":"R","lon":4.83749,"lat":45.73785,"dansTroncon":true},{"nom":"Jean Macé","sens":"R","lon":4.84241,"lat":45.74618,"dansTroncon":true},{"nom":"Saxe - Gambetta","sens":"R","lon":4.84688,"lat":45.75369,"dansTroncon":true},{"nom":"Place Guichard","sens":"R","lon":4.84761,"lat":45.7594,"dansTroncon":true},{"nom":"Gare Part-Dieu V.Merle","sens":"R","lon":4.85725,"lat":45.76162,"dansTroncon":true},{"nom":"Brotteaux","sens":"R","lon":4.85943,"lat":45.76689,"dansTroncon":true},{"nom":"Charpennes Charles Hernu","sens":"R","lon":4.86283,"lat":45.77017,"dansTroncon":true}],"bornes":[]}],"nonPlacees":[]}"""
    }
}
