package com.alertetcl.shared.vehicle3d

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.create

/** Les données d'un véhicule, copiées d'un bloc pour Metal : Swift ne saurait les lire que nombre par nombre. */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object MetalData {
    /** Des sommets, des triangles ou une image. */
    fun bytes(source: ByteArray): NSData =
        source.usePinned { NSData.create(bytes = it.addressOf(0), length = source.size.toULong()) }

    /** Tous les blocs d'une image, dans l'ordre de [Frame.blockOf]. */
    fun uniforms(frame: Frame): NSData =
        frame.uniforms.usePinned { NSData.create(bytes = it.addressOf(0), length = (frame.uniformCount * Float.SIZE_BYTES).toULong()) }
}
