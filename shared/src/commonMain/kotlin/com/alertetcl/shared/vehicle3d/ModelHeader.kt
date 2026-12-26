package com.alertetcl.shared.vehicle3d

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** L'en-tête d'un fichier de modèle : tout ce qui n'est ni un sommet ni une image. */
@Serializable
internal class ModelHeader(
    val vertices: Int,
    val indices: Int,
    /** Taille du paquet une fois déplié. */
    val packed: Int,
    /** Le coin et l'étendue de la boîte où les positions sont rangées, et la lumière la plus forte. */
    val low: List<Double>,
    val extent: Double,
    val light: Double,
    /** Dans l'ordre où on les dessine. */
    val pieces: List<PieceEntry>,
    /** Place et longueur de chaque image, à la suite du paquet. */
    val images: Map<ModelImage, List<Int>>,
    val vehicle: VehicleEntry,
)

/** Une pièce : ses triangles dans le paquet commun, et comment on la dessine. */
@Serializable
internal class PieceEntry(
    val start: Int,
    val count: Int,
    /** Les premiers triangles sont dehors ; les suivants passent sous la peau. */
    val outside: Int? = null,
    val look: Look = Look.PLAIN,
    /** Rugosité, reflet de face, vernis, rugosité du vernis, métal, lumière propre. */
    val material: List<Double>,
    val tint: List<Double> = listOf(1.0, 1.0, 1.0),
    val image: ModelImage? = null,
    /** La voiture dont la pièce reçoit la lumière peinte, 1 ou 2 ; 0 : elle a la sienne. */
    val car: Int = 0,
    /** De combien elle rentre dans la caisse sur le flanc caché, au lieu de dépasser du contour. */
    val inset: Double = 0.0,
    /** De combien elle recule quand on la voit par la tranche, pour ne pas percer la caisse en petits points. */
    val offset: Double = 0.0,
    /** Quand le véhicule saute, le jour passe dessous et l'éclaire. */
    val daylight: Boolean = false,
)

/** Le visage, les os et la lumière peinte d'un véhicule. */
@Serializable
internal class VehicleEntry(
    /** La lumière ambiante, en neuf harmoniques. */
    val harmonics: List<List<Double>>,
    val sizes: ModelSizes,
    /** Le bout de chaque voiture, du côté du soufflet. */
    val frontEnd: Double,
    val rearEnd: Double,
    /** En dessous, la caisse n'est ni blanche ni vernie. */
    val floor: Double,
    /** Hauteur du filet creusé dans la carrosserie, 0 s'il n'y en a pas. */
    val bodyLine: Double,
    /** Couleur de la peau autour de la bouche, des paupières et, si elle brille, de la bouche elle-même. */
    val skin: List<Double>,
    val lid: List<Double>,
    val mouthLight: List<Double>? = null,
    val bones: List<BoneEntry>,
    val wheels: List<WheelEntry>,
    val lightMap: AtlasEntry,
    val paint: AtlasEntry? = null,
    val shadows: List<ShadowEntry>,
    val display: DisplayEntry? = null,
    /** Colonnes et rangs de la grille où les formes de la bouche sont rangées. */
    val mouthColumns: Int,
    val mouthRows: Int,
    /** Le milieu du véhicule, autour duquel il tourne. */
    val middle: Double,
    /** Le cadrage de son dessin fixe : le point visé, puis de combien l'image a glissé à droite et en bas. */
    val drawing: List<Double>,
    /** C'est un bateau : l'eau le berce. */
    val floats: Boolean,
)

@Serializable
internal class BoneEntry(val bone: Bone, val parent: Bone? = null, val at: List<Double>, val axes: List<Double>)

@Serializable
internal class WheelEntry(val bone: Bone, val y: Double)

/** Une planche d'images : une par côté de chaque voiture, sous le nom de [SideOfCar.key]. */
@Serializable
internal class AtlasEntry(val width: Int, val height: Int, val sides: Map<String, List<Double>>)

/** Les côtés d'une voiture, dans l'ordre où le dessin les attend ; [key] est leur nom dans les planches. */
internal enum class SideOfCar(val key: String) { RIGHT("g"), LEFT("d"), TOP("h"), FRONT("f"), REAR("r") }

@Serializable
internal class ShadowEntry(val box: List<Double>, val pivot: List<Double>)

/** La girouette sur l'image du pare-brise, en parts de cette image ; [ratio] est sa hauteur divisée par sa largeur. */
@Serializable
internal class DisplayEntry(val left: Double, val top: Double, val width: Double, val height: Double, val ratio: Double)

/** Les images d'un modèle. */
@Serializable
enum class ModelImage {
    @SerialName("paint") PAINT,
    @SerialName("front") FRONT,
    @SerialName("side") SIDE,
    @SerialName("rear") REAR,
    @SerialName("shadow1") FRONT_SHADOW,
    @SerialName("shadow2") REAR_SHADOW,
}

/** Façon de peindre une pièce ; le programme de la carte graphique lit leur rang ([VehicleShader]). */
@Serializable
internal enum class Look {
    @SerialName("plain") PLAIN,
    @SerialName("body") BODY,
    @SerialName("underside") UNDERSIDE,
    @SerialName("glass") GLASS,
    @SerialName("interior") INTERIOR,
    @SerialName("wheel") WHEEL,
    @SerialName("headlight") HEADLIGHT,
    @SerialName("lamp") LAMP,
    LIP,
    LID,
}
