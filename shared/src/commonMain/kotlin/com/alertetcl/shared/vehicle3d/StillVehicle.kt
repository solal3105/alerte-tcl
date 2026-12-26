package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.MapMiniature
import com.alertetcl.shared.design.MiniaturePicture
import com.alertetcl.shared.design.VehicleDrawing
import com.alertetcl.shared.design.WelcomeFace
import com.alertetcl.shared.models.IntroVehicle

/**
 * Un véhicule peint immobile : la 3D ne sert qu'à faire son image, une fois ; l'interface la déplace ensuite comme n'importe
 * quelle autre.
 */
class StillVehicle(model: Model3D) {
    private val vehicle = Vehicle3D(model)
    private val entry = model.vehicle
    private val faces = WelcomeFace.entries.associateWith { face ->
        Actor().restingPose {
            if (face == WelcomeFace.BLINKING) eyes(EyeShape.CLOSED, 1.0)
            if (face == WelcomeFace.HAPPY) {
                eyes(EyeShape.HAPPY, 1.0)
                say(Mouth(smile = -1.0, big = 1.0), 1.0)
            }
        }
    }

    /** Les triangles de sa bouche ; ses sommets sont dans [Frame.mouth]. */
    val mouthIndices: ByteArray get() = vehicle.mouthIndices

    /** Sa miniature sur la carte ([MapMiniature]), le sol à la place voulue. */
    fun miniature(picture: MiniaturePicture): Frame {
        val pixels = picture.pixels
        val camera = Camera3D(
            azimuth = picture.direction - 180.0, elevation = picture.elevation.toDouble(), distance = 24.0,
            target = Vec3(0.0, entry.middle, 0.0), scale = pixels / MapMiniature.SIDE, x = pixels / 2.0, y = pixels * MapMiniature.GROUND
        )
        return vehicle.frame(faces.getValue(WelcomeFace.CALM), camera, if (picture.light == StageLight.DAY) ON_STREETS else ON_STREETS_AT_NIGHT, pixels, pixels)
    }

    /** Son dessin pour l'accueil, cadré comme les autres ([VehicleDrawing]) et large de [width] points, avec sa ligne sur sa girouette. */
    fun drawing(sign: IntroVehicle, face: WelcomeFace, light: StageLight, width: Int): Frame {
        val height = drawingHeight(width)
        vehicle.display = LedSign(sign.line, sign.destination).still(vehicle.displayColumns)
        val camera = entry.drawnCamera(turn = 0.0, width.toDouble(), height.toDouble(), tall = VehicleDrawing.HEIGHT)
        return vehicle.frame(faces.getValue(face), camera, if (light == StageLight.DAY) ON_GRASS else ON_GRASS_AT_NIGHT, width, height)
    }

    companion object {
        /** La largeur du dessin de l'accueil sur un téléphone, en points : il est peint à cette taille, avec la netteté de l'écran. */
        const val DRAWING_WIDTH = 460.0

        fun drawingHeight(width: Int): Int = (width * VehicleDrawing.HEIGHT / VehicleDrawing.WIDTH).toInt()

        private val ON_STREETS = Lighting(night = 0.0, shadow = 0.8, edge = 0.30, ground = Vec3(0.10, 0.105, 0.115))
        private val ON_STREETS_AT_NIGHT = Lighting(night = 0.62, shadow = 0.8, edge = 0.0, ground = Vec3.ZERO)

        /** Le décor vert de l'accueil éclaire le véhicule par-dessous. */
        private val ON_GRASS = Lighting(night = 0.0, shadow = 0.6, edge = 0.0, ground = Vec3(0.04, 0.42, 0.09))
        private val ON_GRASS_AT_NIGHT = Lighting(night = 0.66, shadow = 0.8, edge = 0.0, ground = ON_GRASS.ground * 0.1)
    }
}
