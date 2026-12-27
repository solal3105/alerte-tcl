package com.alertetcl.shared.geo

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create

/** Les points d'un tracé, copiés d'un bloc pour MapKit : Swift ne saurait les lire que nombre par nombre. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object MapKitData {
    /** Rangés comme des `CLLocationCoordinate2D` : latitude puis longitude, en degrés. */
    fun coordinates(path: LinePath): NSData {
        val degrees = DoubleArray(2 * path.size) { if (it % 2 == 0) path.latitude(it / 2) else path.longitude(it / 2) }
        return if (degrees.isEmpty()) NSData()
        else degrees.usePinned { NSData.create(bytes = it.addressOf(0), length = (degrees.size * Double.SIZE_BYTES).toULong()) }
    }
}
