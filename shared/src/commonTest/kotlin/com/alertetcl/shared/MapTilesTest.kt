package com.alertetcl.shared

import com.alertetcl.shared.geo.GeoRegion
import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.MapTiles
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MapTilesTest {
    private val bellecour = LatLng(45.7578, 4.8320)

    /** De la rue à la ville entière, et où que la carte s'arrête : ce que montrent ses quatre coins est toujours demandé. */
    @Test
    fun everyCornerOfTheMapIsCovered() {
        for (half in listOf(0.002, 0.0075, 0.03, 0.1)) {
            for (step in 0 until 40) {
                val region = GeoRegion(LatLng(45.70 + step * 0.0031, 4.80 + step * 0.0027), half, half)
                val tiles = MapTiles.covering(region).toSet()
                for (latitude in listOf(region.minLatitude, region.center.latitude, region.maxLatitude)) {
                    for (longitude in listOf(region.minLongitude, region.center.longitude, region.maxLongitude)) {
                        assertTrue(MapTiles.at(latitude, longitude) in tiles, "$latitude, $longitude, à $half degrés près")
                    }
                }
            }
        }
    }

    @Test
    fun aStreetTakesAFewTilesAtMost() = assertTrue(MapTiles.covering(GeoRegion(bellecour, 0.0075, 0.0075)).size <= 4)

    /** Dézoomer jusqu'à la France entière ne demande pas plus que la métropole. */
    @Test
    fun aMapSeenFromVeryHighStaysInTheMetropolis() {
        val tiles = MapTiles.covering(GeoRegion(bellecour, 10.0, 10.0))
        assertTrue(tiles.size in 300..500, "${tiles.size} carrés")
        assertTrue(MapTiles.at(bellecour.latitude, bellecour.longitude) in tiles)
        assertEquals(tiles.size, tiles.toSet().size)
    }

    @Test
    fun awayFromLyonThereIsNothingToAsk() = assertEquals(emptyList(), MapTiles.covering(GeoRegion(LatLng(48.8566, 2.3522), 0.02, 0.02)))

    @Test
    fun theBoxHoldsItsTiles() {
        val region = GeoRegion(bellecour, 0.03, 0.03)
        val (west, south, east, north) = MapTiles.boundingBox(MapTiles.covering(region)).split(",").map(String::toDouble)
        assertTrue(west <= region.minLongitude && east >= region.maxLongitude)
        assertTrue(south <= region.minLatitude && north >= region.maxLatitude)
    }
}
