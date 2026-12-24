package com.alertetcl.shared.vehicle3d

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Les os d'un véhicule, les mêmes pour tous ; ceux qu'un modèle n'a pas (le mât d'un bus) ne portent rien. Les sommets
 * des modèles les désignent par leur rang.
 */
@Serializable
internal enum class Bone {
    @SerialName("racine") ROOT,
    @SerialName("chassis") CHASSIS,
    @SerialName("corps") BODY,
    @SerialName("haut") TOP,
    @SerialName("wagon") TRAILER,
    @SerialName("pied") MAST_FOOT,
    @SerialName("panto") MAST,
    @SerialName("brasG") ARM_LEFT,
    @SerialName("brasD") ARM_RIGHT,
    @SerialName("archet") BOW,
    @SerialName("essuie") WIPER,
    @SerialName("oeilG") EYE_LEFT,
    @SerialName("oeilD") EYE_RIGHT,
    @SerialName("phG") UPPER_LID_LEFT,
    @SerialName("phD") UPPER_LID_RIGHT,
    @SerialName("pbG") LOWER_LID_LEFT,
    @SerialName("pbD") LOWER_LID_RIGHT,
}

/** La gauche et la droite du véhicule ; [sign] est le signe de x de ce côté. */
internal enum class Side(val sign: Int, val eye: Bone, val upperLid: Bone, val lowerLid: Bone) {
    LEFT(1, Bone.EYE_LEFT, Bone.UPPER_LID_LEFT, Bone.LOWER_LID_LEFT),
    RIGHT(-1, Bone.EYE_RIGHT, Bone.UPPER_LID_RIGHT, Bone.LOWER_LID_RIGHT);

    val opposite: Side get() = if (this == LEFT) RIGHT else LEFT

    companion object {
        val BOTH = arrayOf(LEFT, RIGHT)
    }
}

/** Ce qu'une pose ajoute au repos d'un os. */
internal data class BoneMove(val rotation: Vec3 = Vec3.ZERO, val translation: Vec3 = Vec3.ZERO, val scale: Vec3 = Vec3.ONE)

/** Les paupières d'un phare : la hauteur de leur bord, la largeur de leur calotte et leur inclinaison, en degrés. */
internal class Eyelids(val upper: Double, val lower: Double, val upperDome: Double, val lowerDome: Double, val slant: Double)

/** Un accessoire posé dans la scène ou sur le toit. [stretch] remplace [scale] quand il s'écrase ou s'étire. */
internal data class PropPose(
    val prop: Prop,
    val rotation: Vec3 = Vec3.ZERO,
    val translation: Vec3 = Vec3.ZERO,
    val scale: Double = 1.0,
    val stretch: Vec3? = null,
    /** Rotation de la pointe molle d'un bonnet. */
    val tip: Vec3 = Vec3.ZERO,
    /** Couleur du verre d'un lumignon, 0xRRGGBB. */
    val glass: Int? = null,
    /** Échelle de sa flamme. */
    val flame: Vec3 = Vec3.ONE,
) {
    fun scaled(k: Double) = copy(scale = scale * k, stretch = stretch?.times(k))
}

/** Une image du personnage : tout ce qu'il faut pour le dessiner. */
internal class Pose(
    val bones: MutableMap<Bone, BoneMove>,
    val lids: Map<Side, Eyelids>,
    /** Taille de la lueur des phares, 1 au repos. */
    val lamp: Double,
    val lookX: Double,
    val lookY: Double,
    val mouth: Mouth,
    /** Le véhicule entier ploie, le toit plus que les roues. */
    val flexX: Double,
    val flexY: Double,
    /** 1 : l'antenne du tram est couchée. */
    val fold: Double,
    val wheels: Double,
    val hat: PropPose?,
    val props: List<PropPose>,
)
