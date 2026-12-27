package com.alertetcl.shared.platform

import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi

/** Le ménage de la mémoire du module partagé sur iPhone, que Kotlin lance de lui-même. */
@OptIn(NativeRuntimeApi::class)
object SharedMemory {
    /**
     * À appeler au lancement : l'application ne s'arrête plus que le temps où Kotlin parcourt ce qu'il garde. D'origine, qui
     * lui demande de la mémoire pendant un ménage attend qu'il soit fini en entier, une dizaine de fois avant que la carte s'ouvre.
     */
    fun cleanWithoutWaiting() {
        GC.pauseOnTargetHeapOverflow = false
    }
}
