package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.MapMiniature

/**
 * Peint la miniature d'un véhicule ([MapMiniature]) : une image fixe, vue de haut, pour chaque direction. La 3D ne sert qu'à
 * faire cette image, une fois ; la carte la déplace ensuite comme n'importe quel repère.
 */
class Miniature(model: Model3D) {
    private val vehicle = Vehicle3D(model)
    private val middle = model.vehicle.middle
    private val atRest = Actor().pose()

    /** Les triangles de sa bouche ; ses sommets sont dans [Frame.mouth]. */
    val mouthIndices: ByteArray get() = vehicle.mouthIndices

    /** Son image de [pixels] points de côté, tourné vers [direction]. */
    fun frame(direction: Int, light: StageLight, pixels: Int): Frame {
        val scale = pixels / MapMiniature.SIDE
        val camera = Camera3D(
            azimuth = MapMiniature.bearing(direction) - 180, elevation = MapMiniature.ELEVATION, distance = 24.0,
            target = Vec3(0.0, middle, 0.0), scale = scale, x = pixels / 2.0, y = pixels * MapMiniature.GROUND
        )
        return vehicle.frame(atRest, camera, if (light == StageLight.DAY) DAY else NIGHT, pixels, pixels)
    }

    private companion object {
        val DAY = Lighting(night = 0.0, shadow = 0.8, edge = 0.30, ground = Vec3(0.10, 0.105, 0.115))
        val NIGHT = Lighting(night = 0.62, shadow = 0.8, edge = 0.0, ground = Vec3.ZERO)
    }
}
