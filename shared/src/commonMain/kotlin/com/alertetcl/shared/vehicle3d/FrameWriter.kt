package com.alertetcl.shared.vehicle3d

/** Écrit les données d'une image, puis de chaque dessin, à la place que leur donne [ShaderLayout]. */
internal class FrameWriter {
    private var values = FloatArray(4 * (ShaderLayout.FRAME_SIZE + 64 * ShaderLayout.DRAW_SIZE))
    private var block = 0
    private val draws = mutableListOf<Draw>()

    fun begin() {
        block = 0
        draws.clear()
        values.fill(0f)
    }

    /** Les prochaines données sont celles d'un nouveau dessin. */
    fun add(draw: Draw) {
        nextBlock()
        draws += draw
    }

    /** Un dernier bloc, qui n'est pas un dessin du véhicule : l'ombre au sol. */
    fun nextBlock() {
        block = if (block == 0) 4 * ShaderLayout.FRAME_SIZE else block + 4 * ShaderLayout.DRAW_SIZE
        if (block + 4 * ShaderLayout.DRAW_SIZE > values.size) values = values.copyOf(values.size * 2)
    }

    fun set(slot: Int, x: Double, y: Double = 0.0, z: Double = 0.0, w: Double = 0.0) {
        val at = block + slot * 4
        values[at] = x.toFloat()
        values[at + 1] = y.toFloat()
        values[at + 2] = z.toFloat()
        values[at + 3] = w.toFloat()
    }

    fun set(slot: Int, xyz: Vec3, w: Double = 0.0) = set(slot, xyz.x, xyz.y, xyz.z, w)

    fun set(slot: Int, xyz: List<Double>, w: Double = 0.0) = set(slot, xyz[0], xyz[1], xyz[2], w)

    /** Les [count] premières lignes d'une matrice, une par groupe. */
    fun set(slot: Int, matrix: Matrix4, count: Int = 3) {
        val at = block + slot * 4
        for (i in 0 until 4 * count) values[at + i] = matrix[i].toFloat()
    }

    fun frame(width: Int, height: Int, mouth: MouthMesh) =
        Frame(width, height, values, block + 4 * ShaderLayout.DRAW_SIZE, draws.toList(), mouth.vertices, mouth.version)
}
