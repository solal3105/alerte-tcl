package com.alertetcl.shared.vehicle3d

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDataCompressionAlgorithmZlib
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.decompressedDataUsingAlgorithm
import platform.posix.memcpy

internal actual fun readModelFile(name: String): ByteArray? =
    NSBundle.mainBundle.pathForResource(name, ofType = "l3d", inDirectory = "modeles3d")
        ?.let { NSData.dataWithContentsOfFile(it) }?.toByteArray()

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal actual fun inflate(bytes: ByteArray, offset: Int, length: Int, size: Int): ByteArray {
    val packed = bytes.usePinned { NSData.create(bytes = it.addressOf(offset), length = length.toULong()) }
    val out = checkNotNull(packed.decompressedDataUsingAlgorithm(NSDataCompressionAlgorithmZlib, error = null)) { "Modèle illisible" }
    check(out.length.toInt() == size) { "Modèle tronqué" }
    return out.toByteArray()
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val out = ByteArray(length.toInt())
    if (out.isNotEmpty()) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}
