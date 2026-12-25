package com.alertetcl.shared.vehicle3d

/**
 * La place de chaque donnée dans les deux blocs que lit la carte graphique, en groupes de quatre nombres : [frame] vaut
 * pour toute l'image, [draw] pour une pièce. Le programme et [FrameWriter] partagent ces constantes.
 */
object ShaderLayout {
    /** Taille des blocs, en groupes de quatre nombres : leurs octets tombent sur un multiple de 256, que tous les téléphones acceptent. */
    const val FRAME_SIZE = 128
    const val DRAW_SIZE = 16

    // Le bloc de l'image
    internal const val VIEW = 0
    internal const val EYE_NIGHT = 4
    internal const val BOX = 5
    internal const val SCREEN = 6
    internal const val FLEX_LIDS = 7
    internal const val GLOWS = 8
    internal const val GROUND_LAMP = 10
    internal const val CAR = 11
    internal const val ATLASES = 12
    internal const val HARMONICS = 13
    internal const val LIGHT_SIDES = 22
    internal const val PAINT_SIDES = 42
    internal const val DISPLAY = 62
    internal const val DOTS = 63
    internal const val BONES = 64
    internal const val TEXT = 115

    // Le bloc d'une pièce
    internal const val LOOK = 0
    internal const val VARNISH = 1
    internal const val SUBSTANCE = 2
    internal const val TINT = 3
    internal const val DAY = 4
    internal const val LID_PLANE = 5
    internal const val RIGID = 6
    internal const val LID_OPENING = 9

    // Le même bloc, pour l'ombre au sol
    internal const val SHADOW_TURNS = 0
    internal const val SHADOW_MOVES = 1
    internal const val SHADOW_BOXES = 3
    internal const val BEAMS = 5
    internal const val SHADOW = 7
    internal const val PIN_SHADOW = 8

    /** Le sol dessiné sous le véhicule : x, y, largeur, longueur. */
    internal val GROUND = doubleArrayOf(-3.2, -4.4, 6.4, 8.4)
}
