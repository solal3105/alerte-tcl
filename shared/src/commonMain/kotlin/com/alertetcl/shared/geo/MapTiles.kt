package com.alertetcl.shared.geo

import kotlin.math.floor

/** Un carré de la carte ([MapTiles]), compté depuis l'équateur et Greenwich. */
data class MapTile(val x: Int, val y: Int)

/**
 * La métropole découpée en carrés d'environ deux kilomètres. Ce que Grand Lyon donne par milliers et qui ne change presque jamais (les
 * arceaux, les places de deux-roues) se demande carré par carré, là où la carte est allée.
 */
object MapTiles {
    /** Le côté d'un carré, en degrés. */
    private const val SIDE = 0.02

    /** Grand Lyon n'a rien au-delà : une carte vue de très haut ne fait pas découper la France entière. */
    private val METROPOLIS_LATITUDES = 45.55..45.95
    private val METROPOLIS_LONGITUDES = 4.68..5.08

    /** Le carré où tombe ce lieu. */
    fun at(latitude: Double, longitude: Double) = MapTile(index(longitude), index(latitude))

    /** Les carrés que touche [region], dans la métropole. */
    fun covering(region: GeoRegion): List<MapTile> {
        val rows = indices(region.minLatitude, region.maxLatitude, METROPOLIS_LATITUDES)
        return indices(region.minLongitude, region.maxLongitude, METROPOLIS_LONGITUDES).flatMap { x -> rows.map { y -> MapTile(x, y) } }
    }

    /** Le rectangle qui les contient tous, comme GeoServer l'attend : ouest, sud, est, nord. */
    fun boundingBox(tiles: List<MapTile>): String =
        listOf(tiles.minOf { it.x }, tiles.minOf { it.y }, tiles.maxOf { it.x } + 1, tiles.maxOf { it.y } + 1).joinToString(",") { "${it * SIDE}" }

    private fun index(degrees: Double) = floor(degrees / SIDE).toInt()

    private fun indices(from: Double, to: Double, within: ClosedFloatingPointRange<Double>) =
        index(maxOf(from, within.start))..index(minOf(to, within.endInclusive))
}
