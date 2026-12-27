package com.alertetcl.shared.vehicle3d

import kotlin.math.abs

/** Où sont les sommets d'un dessin : ceux du modèle, des paupières, ou de la bouche, recalculée. */
enum class Mesh { MODEL, LIDS, MOUTH }

/** Quelles faces on dessine. */
enum class Faces { FRONT, BACK, BOTH }

/** Ce que la bouche fait du pochoir : son ouverture s'y marque, puis on ne dessine que dedans. */
enum class Stencil { NONE, MARK, INSIDE }

/** Les réglages de la carte graphique pour un dessin. */
enum class DrawState(
    val faces: Faces = Faces.FRONT,
    /** Une forme en miroir tourne dans l'autre sens. */
    val isMirrored: Boolean = false,
    /** Mélangé avec ce qui est derrière, la couleur déjà multipliée par l'opacité. */
    val isBlended: Boolean = false,
    val writesColor: Boolean = true,
    val writesDepth: Boolean = true,
    /** Dessiné même derrière ce qui est déjà là. */
    val ignoresDepth: Boolean = false,
    val stencil: Stencil = Stencil.NONE,
    /**
     * Ce qui dépasse d'un plan n'est pas peint. Seul dans ce cas : quand un programme peut renoncer à un point, la carte graphique
     * calcule aussi tout ce qui est caché derrière.
     */
    val isCut: Boolean = false,
) {
    SOLID,
    WHEEL(faces = Faces.BOTH),
    MIRRORED_WHEEL(faces = Faces.BOTH, isMirrored = true),
    MOUTH_MARK(writesColor = false, writesDepth = false, stencil = Stencil.MARK),
    /** Repousse le fond de l'ouverture au plus loin, pour dessiner la bouche dedans. */
    MOUTH_HOLLOW(writesColor = false, ignoresDepth = true, stencil = Stencil.INSIDE),
    MOUTH(stencil = Stencil.INSIDE),
    GLASS_BACK(faces = Faces.BACK),
    GLASS(isBlended = true),
    /** Une paupière, coupée au bord de son phare. */
    LID(isCut = true),
    /** L'ombre au sol, peinte en dernier derrière tout le reste. */
    SHADOW(faces = Faces.BOTH, isBlended = true, writesDepth = false),
}

/** Une suite de triangles à dessiner. Ses données sont dans le bloc de même rang de [Frame.uniforms]. */
class Draw internal constructor(
    val mesh: Mesh,
    val start: Int,
    val count: Int,
    val state: DrawState,
    /** De combien elle recule quand on la voit par la tranche. */
    val depthOffset: Float,
    /** L'image de la vitre. */
    val image: ModelImage?,
)

/** Une image prête à dessiner, de [width] sur [height] points d'écran. */
class Frame internal constructor(
    val width: Int,
    val height: Int,
    /** Le bloc de l'image, celui de chaque dessin, puis celui de l'ombre au sol ([ShaderLayout]). */
    val uniforms: FloatArray,
    val uniformCount: Int,
    val draws: List<Draw>,
    /** Les sommets de la bouche ; ils n'ont changé que si [mouthVersion] a changé. */
    val mouth: ByteArray,
    val mouthVersion: Int,
) {
    /** Où commence le bloc du dessin de ce rang, en nombres ; celui de l'ombre suit le dernier. */
    fun blockOf(draw: Int): Int = 4 * (ShaderLayout.FRAME_SIZE + draw * ShaderLayout.DRAW_SIZE)

    /** Vrai si on ne verrait pas la différence avec une image faite de ces données : moins d'un quart de point. */
    internal fun looksLike(other: FloatArray?): Boolean {
        if (other == null || other.size != uniformCount) return false
        // Le cadrage et la place de l'appareil se comptent de loin : les mêmes écarts s'y voient vingt fois moins
        return other.indices.all { abs(uniforms[it] - other[it]) < (if (it / 4 <= ShaderLayout.EYE_NIGHT) 20f else 1f) / width }
    }
}
