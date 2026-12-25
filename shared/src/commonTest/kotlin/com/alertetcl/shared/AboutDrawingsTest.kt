package com.alertetcl.shared

import com.alertetcl.shared.design.AboutOpening
import com.alertetcl.shared.design.CityPoster
import com.alertetcl.shared.design.Film
import com.alertetcl.shared.design.NetworkPoster
import com.alertetcl.shared.design.NightPoster
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AboutDrawingsTest {
    /** Trente images par seconde, un peu plus longtemps que l'affiche ne bouge. */
    private fun moments(duration: Double) = (0..(30 * (duration + 1)).toInt()).map { it / 30.0 }

    private fun assertGrowsToOne(duration: Double, value: (Double) -> Double) {
        val values = moments(duration).map(value)
        assertEquals(0.0, values.first())
        assertTrue(values.zipWithNext().all { (before, after) -> after >= before })
        assertEquals(1.0, value(duration))
    }

    @Test
    fun theTramFillsTheTopOfThePageOnEveryScreen() {
        for (width in listOf(320.0, 375.0, 430.0, 1024.0)) {
            val opening = AboutOpening(width)
            val filmHeight = opening.filmWidth * Film.ABOUT.height / Film.ABOUT.width
            assertTrue(opening.filmTop < 0 && opening.filmTop + filmHeight > opening.height, "le film dépasse de la scène")
            // Le bord gauche du film est vide : rien du tram ne sort de la page
            assertTrue(opening.filmLeft >= -0.03 * width && opening.filmLeft + opening.filmWidth <= width, "le film tient dans la page : $width")
            val (tip, right, left) = opening.sector
            assertTrue(tip.x in 0.0..width && tip.y in 0.0..opening.height, "la pointe du bleu est derrière le tram")
            assertTrue(right.x > 3 * width && left.y < -1000, "ses bords sortent de la page")
        }
        assertEquals(AboutOpening(430.0).height, AboutOpening(1024.0).height, 0.5, "sur une tablette, il ne grossit plus")
    }

    @Test
    fun theNetworkIsDrawnLineAfterLineWhileTheYearsPass() {
        assertEquals(13, NetworkPoster.lines.size)
        for (line in NetworkPoster.lines) assertGrowsToOne(NetworkPoster.DURATION, line::drawn)
        val halfway = NetworkPoster.lines.map { it.drawn(2.0) }
        assertEquals(halfway.sortedDescending(), halfway)

        for (stop in NetworkPoster.stops) {
            assertEquals(0.0, stop.scale(0.0))
            assertEquals(1.0, stop.scale(NetworkPoster.DURATION))
            assertTrue(stop.at.x in 0.0..NetworkPoster.WIDTH)
        }
        val years = moments(NetworkPoster.DURATION).map(NetworkPoster::year)
        assertEquals((2026..NetworkPoster.LAST_YEAR).toList(), years.distinct())
    }

    @Test
    fun theNightCurvesCrossWhenTheWindowsOpenAndClose() {
        with(NightPoster) {
            for (curve in listOf(outside, inside)) {
                assertEquals(0.0 to WIDTH, curve.first().x to curve.last().x)
                assertTrue(curve.zipWithNext().all { (from, to) -> to.x > from.x }, "le temps n'avance que dans un sens")
                assertTrue(curve.all { it.y in 30.0..FLOOR })
            }
            // Plus bas sur le dessin, il fait plus frais
            val freshHours = outside.zip(inside).filter { (out, home) -> out.y > home.y }.map { it.first.x }
            assertTrue(freshHours.min() <= OPENS && CLOSES <= freshHours.max())
            for (value in listOf(::insideDrawn, ::openHours, ::captions)) assertGrowsToOne(DURATION, value)
            assertEquals(listOf(OPENS, CLOSES), labels.filter { it.isHour }.map { it.x }, "les heures sont écrites sous les bords de la bande")
        }
    }

    @Test
    fun theCityStepsBackThenStays() {
        val zooms = moments(CityPoster.DURATION).map(CityPoster::zoom)
        assertTrue(zooms.zipWithNext().all { (before, after) -> after <= before })
        assertEquals(1.14, zooms.first(), 1e-9)
        assertEquals(1.0, zooms.last())
    }
}
