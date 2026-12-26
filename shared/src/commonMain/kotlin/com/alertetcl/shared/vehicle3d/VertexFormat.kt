package com.alertetcl.shared.vehicle3d

/** Un sommet tel que la carte graphique le lit : 36 octets, l'octet faible d'abord. Les nombres sont la place de chaque champ. */
object VertexFormat {
    const val STRIDE = 36

    /** Trois entiers positifs sur 16 bits, dans la boîte du modèle. */
    const val POSITION = 0

    /** Trois nombres signés sur 10 bits. */
    const val NORMAL = 8

    /** La racine de la lumière reçue, trois nombres sur 10 bits. */
    const val LIGHT = 12

    /** Deux entiers positifs sur 16 bits. */
    const val UV = 16

    /** Quatre octets chacun : la couleur, la lumière propre, les os qui portent le sommet et la part de chacun. */
    const val COLOR = 20
    const val GLOW = 24
    const val BONES = 28
    const val WEIGHTS = 32
}

/** Écrit des sommets, champ par champ. */
internal class VertexWriter(count: Int) {
    val bytes = ByteArray(count * VertexFormat.STRIDE)

    fun position(vertex: Int, axis: Int, value: Int) = bytes.putShort(vertex * VertexFormat.STRIDE + VertexFormat.POSITION + axis * 2, value)

    fun uv(vertex: Int, axis: Int, value: Int) = bytes.putShort(vertex * VertexFormat.STRIDE + VertexFormat.UV + axis * 2, value)

    /** [value] va de -511 à 511. */
    fun normal(vertex: Int, axis: Int, value: Int) = bits(vertex * VertexFormat.STRIDE + VertexFormat.NORMAL, axis, value and 1023)

    /** [value] va de 0 à 1023. */
    fun light(vertex: Int, axis: Int, value: Int) = bits(vertex * VertexFormat.STRIDE + VertexFormat.LIGHT, axis, value)

    fun byte(vertex: Int, field: Int, value: Int) {
        bytes[vertex * VertexFormat.STRIDE + field] = value.toByte()
    }

    /** Range dix bits à la place de l'axe, sans toucher aux deux autres. */
    private fun bits(at: Int, axis: Int, value: Int) {
        val shift = axis * 10
        for (i in 0 until 4) {
            val low = shift - 8 * i
            val mask = (if (low >= 0) 1023 shl low else 1023 shr -low) and 255
            val part = (if (low >= 0) value shl low else value shr -low) and mask
            bytes[at + i] = ((bytes[at + i].toInt() and mask.inv()) or part).toByte()
        }
    }
}

internal fun ByteArray.putShort(at: Int, value: Int) {
    this[at] = value.toByte()
    this[at + 1] = (value shr 8).toByte()
}
