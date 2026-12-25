package com.alertetcl.shared.vehicle3d

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import com.alertetcl.shared.vehicle3d.ShaderLayout as At

/** Dessine un véhicule dans une pose : la liste de ses pièces, dans l'ordre, et les données de chacune. */
internal class Vehicle3D(private val model: Model3D) {
    private val header = model.header
    private val entry = model.vehicle
    private val sizes = entry.sizes
    private val skeleton = Skeleton(
        bones = entry.bones.map { Skeleton.BoneRest(it.bone, it.parent, matrix(it.axes, it.at)) },
        sizes = sizes,
        axles = entry.wheels.map { Skeleton.Axle(it.bone, it.y) }
    )
    private val mouth = MouthMesh(model)
    private val writer = FrameWriter()

    /** Où se plante le repère de position, et de quoi lire ses points, qui ne sont pas rangés dans la boîte du modèle. */
    private val pinPlace = WelcomeStage.PIN + Vec3(0.0, entry.middle, 0.0)
    private val pinBox = (1 / header.extent).let { k ->
        Matrix4.of(translation = Vec3(header.low[0], header.low[1], header.low[2]) * -k - Vec3(0.5, 0.5), scale = Vec3.ONE * k)
    }
    private val glass = header.pieces.filter { it.look == Look.GLASS }
    private val wheel = header.pieces.find { it.look == Look.WHEEL }
    private val headlight = header.pieces.first { it.look == Look.HEADLIGHT }
    private val lamp = header.pieces.first { it.look == Look.LAMP }
    private val solid = header.pieces - glass.toSet() - setOfNotNull(wheel, headlight, lamp)

    val mouthIndices: ByteArray get() = mouth.indices

    /** Combien de colonnes de points tiennent sur la girouette ; 0 pour un véhicule qui n'en a pas. */
    val displayColumns: Int = entry.display?.let { (it.width / (it.height * it.ratio / DISPLAY_ROWS)).toInt() - 1 } ?: 0

    /** Les colonnes allumées sur la girouette ([LedSign]). */
    var display: List<Int> = emptyList()

    /** [pin] : le repère de position, s'il est à côté de lui. */
    fun frame(pose: Pose, camera: Camera3D, light: Lighting, width: Int, height: Int, pin: PinPose? = null): Frame {
        val placed = skeleton.lookAt(camera.position, pose, skeleton.place(pose))
        val jump = max(0.0, placed.getValue(Bone.CHASSIS)[11] - CHASSIS_HEIGHT + sizes.ground)
        writer.begin()
        writeFrame(pose, camera, light, width, height, placed)
        val day = (UNDER_LIGHT + light.ground * 0.6) * (min(1.0, jump / 0.16) * (1 - 0.8 * light.night))
        for (piece in solid) drawPiece(piece, if (piece.daylight) day else Vec3.ZERO)
        wheel?.let { drawWheels(it, pose, placed, day) }
        for (side in Side.BOTH) drawEye(pose, placed, side)
        pin?.takeIf { it.size > 0.01 }?.let(::drawPin)
        mouth.show(pose.mouth)
        drawMouth(skeleton.skin(Bone.BODY, placed))
        for (piece in glass) add(piece, piece.start, piece.count, DrawState.GLASS_BACK, THROUGH_SKIN)
        for (piece in glass) add(piece, piece.start, piece.count, DrawState.GLASS)
        for (side in Side.BOTH) drawLids(pose, placed, side)
        writer.nextBlock()
        writeShadow(pose, light, placed, jump)
        pin?.let { writer.set(At.PIN_SHADOW, pinPlace.x, pinPlace.y, 0.16 + 0.30 * it.height, 0.5 * it.size / (1 + 5 * it.height)) }
        return writer.frame(mouth)
    }

    private fun writeFrame(pose: Pose, camera: Camera3D, light: Lighting, width: Int, height: Int, placed: Map<Bone, Matrix4>) {
        writer.set(At.VIEW, camera.view(width.toDouble(), height.toDouble()), count = 4)
        writer.set(At.EYE_NIGHT, camera.position, light.night)
        writer.set(At.BOX, header.low, header.extent)
        writer.set(At.SCREEN, width.toDouble(), height.toDouble(), MARGIN, light.edge)
        writer.set(At.FLEX_LIDS, pose.flexX, pose.flexY, sizes.lidOuter, sizes.lidInner)
        Side.BOTH.forEachIndexed { i, side ->
            writer.set(At.GLOWS + i, skeleton.restOf(side.eye).translation, min(1.2, skeleton.lampSize(pose, side)))
        }
        writer.set(At.GROUND_LAMP, light.ground, sizes.lamp)
        writer.set(At.CAR, entry.frontEnd, entry.rearEnd, entry.floor, entry.bodyLine)
        val paint = entry.paint
        writer.set(At.ATLASES, entry.lightMap.width.toDouble(), entry.lightMap.height.toDouble(), paint?.width?.toDouble() ?: 0.0, paint?.height?.toDouble() ?: 0.0)
        entry.harmonics.forEachIndexed { i, harmonic -> writer.set(At.HARMONICS + i, harmonic) }
        for (car in 1..2) for (side in SideOfCar.entries) {
            val slot = 2 * ((car - 1) * SideOfCar.entries.size + side.ordinal)
            entry.lightMap.sides[side.key + car]?.let { (y, columns, rows, u, v, step) ->
                writer.set(At.LIGHT_SIDES + slot, y, columns, rows, step)
                writer.set(At.LIGHT_SIDES + slot + 1, u, v)
            }
            paint?.sides?.get(side.key + car)?.let { (x, y, w, h, u, v, scale) ->
                writer.set(At.PAINT_SIDES + slot, x, y, w, h)
                writer.set(At.PAINT_SIDES + slot + 1, u, v, scale)
            }
        }
        writeDisplay()
        for (bone in Bone.entries) writer.set(At.BONES + 3 * bone.ordinal, skeleton.skin(bone, placed))
    }

    /** Le texte tient dans la hauteur de la girouette, ou dans sa largeur s'il est long. */
    private fun writeDisplay() {
        val place = entry.display ?: return
        val columns = display.take(MAX_COLUMNS)
        val pitch = min(place.height * place.ratio / DISPLAY_ROWS, place.width / (columns.size + 1))
        writer.set(
            At.DISPLAY, place.left + place.width / 2 - columns.size * pitch / 2,
            place.top + place.height / 2 - 3.5 * pitch / place.ratio, 1 / pitch, place.ratio / pitch
        )
        writer.set(At.DOTS, columns.size.toDouble())
        val groups = columns.chunked(3) { three -> three.foldIndexed(0) { i, bits, column -> bits or (column shl 7 * i) }.toDouble() }
        groups.chunked(4).forEachIndexed { i, four ->
            writer.set(At.TEXT + i, four[0], four.getOrElse(1) { 0.0 }, four.getOrElse(2) { 0.0 }, four.getOrElse(3) { 0.0 })
        }
    }

    /** Une pièce portée par ses os. Ce qui passe sous la peau recule d'un rien quand on le voit par la tranche. */
    private fun drawPiece(piece: PieceEntry, day: Vec3) {
        val outside = piece.outside ?: if (piece.offset > 0) 0 else piece.count
        if (outside > 0) add(piece, piece.start, outside, DrawState.SOLID, day = day)
        if (outside < piece.count) {
            add(piece, piece.start + outside, piece.count - outside, DrawState.SOLID, if (piece.offset > 0) piece.offset else THROUGH_SKIN, day)
        }
    }

    private fun drawWheels(piece: PieceEntry, pose: Pose, placed: Map<Bone, Matrix4>, day: Vec3) {
        for (wheel in skeleton.wheels(pose, placed)) {
            add(piece, piece.start, piece.count, if (wheel.isMirrored) DrawState.MIRRORED_WHEEL else DrawState.WHEEL, day = day, rigid = wheel.matrix)
        }
    }

    /** Le globe du phare et, dedans, sa lampe, qui rétrécit quand il s'éteint. */
    private fun drawEye(pose: Pose, placed: Map<Bone, Matrix4>, side: Side) {
        val size = skeleton.lampSize(pose, side)
        val at = placed.getValue(side.eye)
        add(headlight, headlight.start, headlight.count, DrawState.SOLID, rigid = at, fixedLight = 0.8, lampSize = size)
        if (size > 0.02) add(lamp, lamp.start, lamp.count, DrawState.SOLID, rigid = at * Matrix4.of(scale = Vec3(size, 1.0, size)), fixedLight = 1.0, lampSize = size)
    }

    /** Le repère de position, un de ses ronds blancs tourné vers nous. */
    private fun drawPin(pin: PinPose) {
        val size = PIN_SIZE * pin.size
        val wide = size / sqrt(1 + pin.stretch)
        val at = Matrix4.of(Vec3(0.0, 0.0, pin.turn - 36), pinPlace + Vec3(0.0, 0.0, pin.height), Vec3(wide, wide, size * (1 + pin.stretch)))
        writer.add(Draw(Mesh.PIN, 0, PinMesh.indices.size / 2, DrawState.SOLID, 0f, null))
        describe(Look.PLAIN, 0, 0.97, true, VARNISHED, PAINTED, rigid = at * pinBox)
    }

    /** L'ouverture se découpe dans la face, puis on dessine ce qu'on voit dedans. */
    private fun drawMouth(at: Matrix4) {
        val hollow = entry.mouthLight == null
        addSoft(mouth.hole, DrawState.MOUTH_MARK, MOUTH, at = at)
        addSoft(mouth.hole, DrawState.MOUTH_HOLLOW, MOUTH, at = at, isFar = true)
        addSoft(mouth.lip, DrawState.MOUTH, VARNISHED, entry.skin, Look.LIP, at, car = 1, isLive = false)
        addSoft(mouth.inside, DrawState.MOUTH, if (hollow) MOUTH else GLOWING, entry.mouthLight ?: MOUTH_COLOR, at = at)
        if (mouth.isOpen && hollow) addSoft(mouth.tongue, DrawState.MOUTH, TONGUE, TONGUE_COLOR, at = at)
    }

    /** Elles viennent après les vitres : fermées, elles montent jusque derrière le bas du pare-brise. */
    private fun drawLids(pose: Pose, placed: Map<Bone, Matrix4>, side: Side) {
        val eye = placed.getValue(side.eye)
        val forward = Vec3(eye[1], eye[5], eye[9]).normalized()
        val limit = forward.dot(eye.translation) - 0.15 * sizes.eye
        val lids = pose.lids.getValue(side)
        for ((bone, opening) in listOf(side.upperLid to lids.upperDome, side.lowerLid to lids.lowerDome)) {
            writer.add(Draw(Mesh.LIDS, 0, LidMesh.indices.size / 2, DrawState.SOLID, 0.4f, null))
            describe(Look.LID, 0, 0.97, true, VARNISHED, entry.lid, lampSize = skeleton.lampSize(pose, side), rigid = placed.getValue(bone))
            writer.set(At.LID_PLANE, forward, limit)
            writer.set(At.LID_OPENING, opening * RADIANS)
        }
    }

    private fun add(
        piece: PieceEntry, start: Int, count: Int, state: DrawState, offset: Double = 0.0, day: Vec3 = Vec3.ZERO,
        rigid: Matrix4? = null, fixedLight: Double = 0.0, lampSize: Double = 0.0,
    ) {
        writer.add(Draw(Mesh.MODEL, start, count, state, offset.toFloat(), piece.image))
        describe(piece.look, piece.car, fixedLight, fixedLight > 0, piece.material, piece.tint, header.light, piece.inset, lampSize, day, rigid)
    }

    private fun addSoft(
        part: MouthMesh.Part, state: DrawState, material: List<Double>, tint: List<Double> = MOUTH_COLOR, look: Look = Look.PLAIN,
        at: Matrix4, car: Int = 0, isLive: Boolean = true, isFar: Boolean = false,
    ) {
        writer.add(Draw(Mesh.MOUTH, part.start, part.count, state, 0f, null))
        describe(look, car, 0.0, isLive, material, tint, rigid = at, isFar = isFar)
    }

    private fun describe(
        look: Look, car: Int, fixedLight: Double, isLive: Boolean, material: List<Double>, tint: List<Double>, lightScale: Double = 1.0,
        inset: Double = 0.0, lampSize: Double = 0.0, day: Vec3 = Vec3.ZERO, rigid: Matrix4? = null, isFar: Boolean = false,
    ) {
        val (rough, facing, coat, coatRough, metal) = material
        writer.set(At.LOOK, look.ordinal.toDouble(), car.toDouble(), fixedLight, if (isLive) 1.0 else 0.0)
        writer.set(At.VARNISH, rough, facing, coat, coatRough)
        writer.set(At.SUBSTANCE, metal, material[5], inset, lampSize)
        writer.set(At.TINT, tint, lightScale)
        writer.set(At.DAY, day, if (rigid == null) 0.0 else if (isFar) 2.0 else 1.0)
        rigid?.let { writer.set(At.RIGID, it) }
    }

    /** L'ombre de chaque voiture la suit au sol et tourne avec elle ; la nuit, les phares éclairent devant. */
    private fun writeShadow(pose: Pose, light: Lighting, placed: Map<Bone, Matrix4>, jump: Double) {
        val turns = DoubleArray(4)
        listOf(Bone.BODY to ModelImage.FRONT_SHADOW, Bone.TRAILER to ModelImage.REAR_SHADOW).forEachIndexed { i, (bone, image) ->
            if (model.image(image) == null) return@forEachIndexed
            val (box, pivot) = entry.shadows[i].let { it.box to it.pivot }
            val carried = skeleton.skin(bone, placed)
            val heading = atan2(carried[4], carried[0])
            val c = cos(heading)
            val s = sin(heading)
            val at = carried.transform(Vec3(pivot[0], pivot[1]))
            val lift = if (bone == Bone.BODY) jump else max(0.0, placed.getValue(bone)[11] - skeleton.restOf(bone)[11] + sizes.ground)
            turns[2 * i] = c
            turns[2 * i + 1] = s
            writer.set(At.SHADOW_MOVES + i, at.x - (c * pivot[0] - s * pivot[1]), at.y - (s * pivot[0] + c * pivot[1]), lift)
            writer.set(At.SHADOW_BOXES + i, box[0], box[1], box[2], box[3])
        }
        writer.set(At.SHADOW_TURNS, turns[0], turns[1], turns[2], turns[3])
        Side.BOTH.forEachIndexed { i, side ->
            val eye = placed.getValue(side.eye).translation
            writer.set(At.BEAMS + i, eye.x, eye.y - 0.10, 0.0, light.night * 0.62 * min(1.0, skeleton.lampSize(pose, side)) * max(0.0, 1 - 1.2 * jump))
        }
        writer.set(At.SHADOW, turns[0], turns[1], 0.0, light.shadow)
    }

    private companion object {
        /** La hauteur du châssis au repos : au-dessus, le véhicule a quitté le sol. */
        const val CHASSIS_HEIGHT = 0.10

        /** Au bord de l'image, l'ombre s'éteint au lieu d'être coupée net. */
        const val MARGIN = 0.13
        const val THROUGH_SKIN = 1.5
        const val PIN_SIZE = 1.12
        /** Les sept rangs d'une lettre, et un peu d'air au-dessus et en dessous. */
        const val DISPLAY_ROWS = 8.2
        const val MAX_COLUMNS = 4 * 3 * (At.FRAME_SIZE - At.TEXT)
        val UNDER_LIGHT = Vec3(0.20, 0.22, 0.27)

        // Rugosité, reflet de face, vernis, rugosité du vernis, métal, lumière propre
        val VARNISHED = listOf(0.38, 0.35, 0.55, 0.07, 0.0, 0.0)
        val MOUTH = listOf(0.45, 0.3, 0.0, 0.1, 0.0, 0.0)
        val GLOWING = listOf(0.30, 0.5, 1.0, 0.03, 0.0, 0.72)
        val TONGUE = listOf(0.45, 0.5, 0.2, 0.2, 0.0, 0.0)
        val MOUTH_COLOR = listOf(0.0110, 0.0284, 0.0595)
        val TONGUE_COLOR = listOf(1.0, 0.2122, 0.2384)

        /** Sa couleur est celle de ses sommets. */
        val PAINTED = listOf(1.0, 1.0, 1.0)

        operator fun <T> List<T>.component6() = this[5]
        operator fun <T> List<T>.component7() = this[6]

        fun matrix(axes: List<Double>, at: List<Double>) = Matrix4(
            doubleArrayOf(
                axes[0], axes[1], axes[2], at[0],
                axes[3], axes[4], axes[5], at[1],
                axes[6], axes[7], axes[8], at[2],
                0.0, 0.0, 0.0, 1.0
            )
        )
    }
}
