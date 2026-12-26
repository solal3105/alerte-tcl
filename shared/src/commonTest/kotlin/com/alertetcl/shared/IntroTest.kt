package com.alertetcl.shared

import com.alertetcl.shared.models.Intro
import com.alertetcl.shared.models.IntroEnding
import com.alertetcl.shared.models.IntroProgress
import com.alertetcl.shared.models.IntroStep
import com.alertetcl.shared.models.IntroVehicle
import com.alertetcl.shared.models.LineRegistry
import com.alertetcl.shared.models.TimetableDirectionSummary
import com.alertetcl.shared.models.TimetableIndex
import com.alertetcl.shared.models.TimetableLineSummary
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.models.WelcomeCast
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class IntroTest {
    private val index = TimetableIndex(
        validFrom = "2026-12-24", validTo = "2027-03-01",
        lines = listOf(Triple("C3", "trolleybus", "Gare Saint-Paul"), Triple("N1", "ferry", " ")).map { (line, mode, headsign) ->
            TimetableLineSummary(line, key = line, mode = mode, directions = listOf(TimetableDirectionSummary("A", headsign), TimetableDirectionSummary("R", "Retour")))
        }
    )

    @Test
    fun aNewcomerIsWelcomedThenChoosesLinesAndGivesThePositionOrNot() {
        assertEquals(listOf(IntroStep.WELCOME, IntroStep.LINES, IntroStep.POSITION), Intro.steps(Intro.NEVER_SEEN, asksPosition = true))
        assertEquals(listOf(IntroStep.WELCOME, IntroStep.LINES), Intro.steps(Intro.NEVER_SEEN, asksPosition = false), "déjà répondu : on ne redemande pas")
    }

    @Test
    fun whoeverHadTheAppSeesOnePageOnceAfterTheUpdate() {
        for (seen in 1 until Intro.REVISION) assertEquals(listOf(IntroStep.NEWS), Intro.steps(seen, asksPosition = true))
        assertEquals(emptyList(), Intro.steps(Intro.REVISION, asksPosition = true))
        assertEquals(emptyList(), Intro.steps(Intro.REVISION + 1, asksPosition = true), "retour à une version plus ancienne")
    }

    @Test
    fun theVehicleOfTheLastChosenLineIsOnStage() {
        LineRegistry.apply(index)
        assertEquals(IntroVehicle(VehicleModel.TRAM), Intro.vehicle(emptyList(), index), "le tram de l'icône")
        assertEquals(IntroVehicle(VehicleModel.TROLLEYBUS, "C3", "Gare Saint-Paul"), Intro.vehicle(listOf("N1", "C3"), index))
        assertEquals(IntroVehicle(VehicleModel.NAVIGONE, "N1"), Intro.vehicle(listOf("C3", "N1"), index), "une destination vide ne s'affiche pas")
        assertEquals(IntroVehicle(VehicleModel.TROLLEYBUS, "C3"), Intro.vehicle(listOf("C3"), null), "sans réseau, le numéro seul")
    }

    @Test
    fun theLinesStepAsksForALineOrToSkip() {
        assertEquals(null to "Choisir plus tard", with(IntroStep.LINES) { main(followsLines = false) to skip(followsLines = false) })
        assertEquals("Continuer" to null, with(IntroStep.LINES) { main(followsLines = true) to skip(followsLines = true) })
        for (followsLines in listOf(true, false)) {
            assertEquals("Commencer" to null, with(IntroStep.WELCOME) { main(followsLines) to skip(followsLines) })
            assertEquals("Utiliser ma position" to "Plus tard", with(IntroStep.POSITION) { main(followsLines) to skip(followsLines) })
        }
    }

    @Test
    fun theWelcomeGoesForwardAndBackWithOneVehicleOnStage() {
        LineRegistry.apply(index)
        val start = IntroProgress(Intro.steps(Intro.NEVER_SEEN, asksPosition = true))
        assertEquals(IntroStep.WELCOME, start.step)
        assertFalse(start.canGoBack)
        val lines = start.next()
        assertEquals(IntroStep.LINES, lines.step)
        assertEquals(start, lines.back())

        val boat = lines.choosing("C3", isChosen = true, index).choosing("N1", isChosen = true, index)
        assertEquals(listOf("C3", "N1"), boat.chosen)
        assertEquals("N1", boat.cast.members.last().vehicle.line)
        val bus = boat.choosing("N1", isChosen = false, index)
        assertEquals("C3", bus.cast.members.last().vehicle.line, "la ligne retirée laisse la place à la précédente")
        assertEquals(VehicleModel.TRAM, bus.choosing("C3", isChosen = false, index).cast.members.last().vehicle.model)

        val last = bus.next()
        assertTrue(last.isLast)
        assertTrue(last.ending(isLocated = false).cast.members.all { it.role == WelcomeCast.Role.LEAVING })
    }

    @Test
    fun theVehicleStaysOnlyIfThePositionHasJustBeenGiven() {
        val last = IntroProgress(Intro.steps(Intro.NEVER_SEEN, asksPosition = true)).next().next()
        assertFalse(last.isOver)
        val away = last.ending(isLocated = false)
        assertEquals(IntroEnding.AWAY, away.ending)
        assertFalse(away.canGoBack, "on ne revient pas en arrière pendant que la carte se découvre")
        val located = last.ending(isLocated = true)
        assertEquals(IntroEnding.LOCATED, located.ending)
        assertFalse(located.cast.members.any { it.role == WelcomeCast.Role.LEAVING }, "le véhicule reste pour la fêter")
        val news = IntroProgress(listOf(IntroStep.NEWS)).ending(isLocated = true)
        assertEquals(IntroEnding.AWAY, news.ending, "la page des nouveautés n'a rien demandé")
        assertTrue(news.cast.members.all { it.role == WelcomeCast.Role.LEAVING })
    }

    @Test
    fun theVehicleAlwaysKeepsRoomAboveTheCard() {
        val steps = Intro.steps(Intro.NEVER_SEEN, asksPosition = true)
        for (height in listOf(568.0, 667.0, 800.0, 932.0, 1366.0)) {
            val card = IntroProgress.linesCardHeight(height)
            assertTrue(card <= IntroProgress.tallestCard(height))
            val area = IntroProgress(steps).next().shot(width = 390.0, height = height, statusBar = 24.0, card = card, mapCenter = height / 2).area
            assertTrue(area.bottom - area.top >= 100, "$area")
        }
    }

    @Test
    fun theTextsStayShort() {
        assertTrue(IntroStep.entries.all { it.title.length <= 45 && it.body.length <= 180 })
    }
}
