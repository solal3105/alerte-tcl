package com.alertetcl.shared.vehicle3d

/** Le fichier d'un modèle embarqué dans l'application (dossier `modeles3d`). */
internal expect fun readModelFile(name: String): ByteArray?

/** Déplie [length] octets compressés (deflate sans en-tête) à partir de [offset] ; le résultat en fait [size]. */
internal expect fun inflate(bytes: ByteArray, offset: Int, length: Int, size: Int): ByteArray
