package com.alertetcl.shared

import com.alertetcl.shared.geo.FlatPath
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.LinePath
import com.alertetcl.shared.geo.flat
import kotlinx.serialization.json.Json
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Les tracés des lignes, tels que l'application les garde : plus légers que ceux de Grand Lyon sans que la carte y perde. */
class LinePathTest {
    /** Un point tous les dix mètres environ, le long d'une rue qui serpente. */
    private val street = List(500) { LatLng(45.75 + it * 9e-5, 4.83 + 3e-4 * sin(it / 9.0)) }

    @Test
    fun keepsOnlyThePointsThatShapeTheLine() {
        // Vers le nord, à quelques centimètres près, puis un angle droit
        val north = List(20) { LatLng(45.75 + it * 1e-4, 4.83 + it % 2 * 1e-6) }
        val corner = LatLng(45.75 + 20e-4, 4.83)
        val east = LatLng(45.75 + 20e-4, 4.84)
        assertEquals(listOf(north.first(), corner, east), LinePath.of(north + corner + east).points)
    }

    @Test
    fun staysWithinAMetreOfTheOriginal() {
        val path = LinePath.of(street)
        assertTrue(path.size < street.size / 2, "${path.size} points gardés")
        val kept = FlatPath(path.points.map(::flat))
        for (place in street.map(::flat)) {
            assertTrue((1 until kept.size).any { kept.closest(it, place, reach = 1.1) != null }, "${place.toLatLng()} est trop loin du tracé gardé")
        }
    }

    @Test
    fun readsBackWhatItWrote() {
        val path = LinePath.of(street)
        assertEquals(path.points, LinePath.decoded(path.encoded()).points)
        // De l'autre côté du globe aussi
        val far = listOf(LatLng(-33.856784, -151.215297), LatLng(0.0, 0.0), LatLng(89.999999, 179.999999))
        assertEquals(far, LinePath.decoded(LinePath.of(far).encoded()).points)
    }

    @Test
    fun acceptsTheShortestPaths() {
        for (size in 0..2) assertEquals(street.take(size).size, LinePath.of(street.take(size)).size)
        assertEquals(0, LinePath.decoded("").size)
    }

    @Test
    fun readsGeoJson() {
        val text = "[[4.83,45.75],[4.84,45.76,170.5],[400,45.75],[4.83,45.77]]"
        assertEquals(listOf(LatLng(45.75, 4.83), LatLng(45.76, 4.84), LatLng(45.77, 4.83)), Json.decodeFromString<LinePath>(text).points)
    }
}
