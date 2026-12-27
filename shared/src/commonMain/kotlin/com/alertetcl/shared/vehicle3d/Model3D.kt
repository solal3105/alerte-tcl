package com.alertetcl.shared.vehicle3d

import kotlinx.serialization.json.Json

/**
 * Un véhicule lu dans son fichier, prêt pour la carte graphique : ses sommets ([VertexFormat]), ses triangles, sa
 * lumière peinte et ses images.
 */
class Model3D private constructor(
    internal val header: ModelHeader,
    /** Tous les sommets, bout à bout. */
    val vertices: ByteArray,
    /** Tous les triangles : trois numéros de sommet, sur deux octets chacun. */
    val indices: ByteArray,
    /** La lumière de la carrosserie : quatre nombres à virgule sur deux octets par point. */
    val lightMap: ByteArray,
    internal val mouthShapes: List<MouthShape>,
    private val images: Map<ModelImage, ByteArray>,
) {
    internal val vehicle: VehicleEntry get() = header.vehicle

    val lightMapWidth: Int get() = vehicle.lightMap.width
    val lightMapHeight: Int get() = vehicle.lightMap.height

    /** L'image telle qu'elle est rangée (webp), à déplier par le téléphone. */
    fun image(kind: ModelImage): ByteArray? = images[kind]

    /** Les points et les normales de la bouche dans une de ses formes, trois nombres par point. */
    internal class MouthShape(val points: FloatArray, val normals: FloatArray)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** Le modèle embarqué sous ce nom ; nul s'il manque ou ne se lit pas : l'écran garde alors son dessin fixe. */
        fun load(name: String): Model3D? = readModelFile(name)?.let { file -> runCatching { read(file) }.getOrNull() }

        /** Le fichier : longueur de l'en-tête, longueur du paquet, l'en-tête en JSON, le paquet compressé, les images. */
        internal fun read(file: ByteArray): Model3D {
            val headerSize = file.intAt(0)
            val packedSize = file.intAt(4)
            val header = json.decodeFromString<ModelHeader>(file.decodeToString(8, 8 + headerSize))
            val packed = Unpacker(inflate(file, 8 + headerSize, packedSize, header.packed))
            val vertices = packed.vertices(header.vertices)
            val indices = packed.triangles(header.indices)
            val lightMap = packed.halfFloats(header.vehicle.lightMap.width * header.vehicle.lightMap.height)
            val mouthPoints = header.vehicle.mouthColumns * header.vehicle.mouthRows
            val shapes = List(Mouth.SHAPES.size) {
                MouthShape(
                    packed.triplets(mouthPoints, signed = false) { x, axis -> (header.low[axis] + x / 65535.0 * header.extent).toFloat() },
                    packed.triplets(mouthPoints, signed = true) { x, _ -> (x / 32767.0).toFloat() }
                )
            }
            val imagesAt = 8 + headerSize + packedSize
            val images = header.images.mapValues { (_, place) -> file.copyOfRange(imagesAt + place[0], imagesAt + place[0] + place[1]) }
            return Model3D(header, vertices, indices, lightMap, shapes, images)
        }

        private fun ByteArray.intAt(at: Int) =
            (0 until 4).fold(0) { value, i -> value or ((this[at + i].toInt() and 255) shl (8 * i)) }
    }
}

/**
 * Relit les suites de nombres d'un fichier de modèle. Chacune est écrite en écarts d'un nombre au suivant, le signe dans
 * le bit de poids faible, les octets faibles d'abord et les forts ensuite : c'est ce qui se comprime le mieux.
 */
private class Unpacker(private val bytes: ByteArray) {
    private var at = 0

    private inline fun numbers(count: Int, bits: Int, use: (index: Int, value: Int) -> Unit) {
        val mask = (1 shl bits) - 1
        val high = if (bits > 8) at + count else -1
        var value = 0
        for (i in 0 until count) {
            var step = bytes[at + i].toInt() and 255
            if (high >= 0) step = step or ((bytes[high + i].toInt() and 255) shl 8)
            value = (value + ((step ushr 1) xor -(step and 1))) and mask
            use(i, value)
        }
        at += if (bits > 8) 2 * count else count
    }

    fun vertices(count: Int): ByteArray {
        val out = VertexWriter(count)
        for (k in 0 until 3) numbers(count, 16) { i, v -> out.position(i, k, v) }
        for (k in 0 until 3) numbers(count, 16) { i, v -> out.normal(i, k, v.toShort().toInt()) }
        for (k in 0 until 3) numbers(count, 16) { i, v -> out.light(i, k, v) }
        for (k in 0 until 2) numbers(count, 16) { i, v -> out.uv(i, k, v) }
        for (field in intArrayOf(VertexFormat.COLOR, VertexFormat.GLOW, VertexFormat.BONES)) {
            for (k in 0 until 3) numbers(count, 8) { i, v -> out.byte(i, field + k, v) }
        }
        val rest = IntArray(count) { 255 }
        for (k in 0 until 2) numbers(count, 8) { i, v -> out.byte(i, VertexFormat.WEIGHTS + k, v); rest[i] -= v }
        for (i in 0 until count) out.byte(i, VertexFormat.WEIGHTS + 2, rest[i])
        return out.bytes
    }

    /** Un triangle : son premier sommet s'écrit depuis celui du triangle d'avant, les deux autres depuis le premier. */
    fun triangles(count: Int): ByteArray {
        val out = ByteArray(count * 2)
        val first = IntArray(count / 3)
        numbers(count / 3, 16) { i, v -> first[i] = v; out.putShort(i * 6, v) }
        for (k in 1 until 3) numbers(count / 3, 16) { i, v -> out.putShort(i * 6 + k * 2, first[i] + v) }
        return out
    }

    /** Trois nombres à virgule sur deux octets par point, et 1 pour le quatrième. */
    fun halfFloats(count: Int): ByteArray {
        val out = ByteArray(count * 8)
        for (k in 0 until 3) numbers(count, 16) { i, v -> out.putShort(i * 8 + k * 2, v) }
        for (i in 0 until count) out.putShort(i * 8 + 6, HALF_FLOAT_ONE)
        return out
    }

    inline fun triplets(count: Int, signed: Boolean, read: (value: Int, axis: Int) -> Float): FloatArray {
        val out = FloatArray(count * 3)
        for (k in 0 until 3) numbers(count, 16) { i, v -> out[i * 3 + k] = read(if (signed) v.toShort().toInt() else v, k) }
        return out
    }

    private companion object {
        const val HALF_FLOAT_ONE = 0x3C00
    }
}
