package com.alertetcl.shared.vehicle3d

import android.content.res.AssetManager
import java.util.zip.Inflater

/** Les fichiers embarqués, donnés au démarrage par `AndroidBundleSetup.install`. */
internal object ModelAssets {
    private var assets: AssetManager? = null

    fun use(assets: AssetManager) {
        this.assets = assets
    }

    fun read(name: String): ByteArray? = runCatching { assets?.open("$name.l3d")?.use { it.readBytes() } }.getOrNull()
}

internal actual fun readModelFile(name: String): ByteArray? = ModelAssets.read(name)

internal actual fun inflate(bytes: ByteArray, offset: Int, length: Int, size: Int): ByteArray {
    val inflater = Inflater(true)
    try {
        inflater.setInput(bytes, offset, length)
        val out = ByteArray(size)
        var done = 0
        while (done < size) {
            val count = inflater.inflate(out, done, size - done)
            check(count > 0) { "Modèle tronqué" }
            done += count
        }
        return out
    } finally {
        inflater.end()
    }
}
