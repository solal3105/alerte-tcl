package com.alertetcl.shared.vehicle3d

import com.alertetcl.shared.design.VehicleDrawing
import kotlin.math.cos
import kotlin.math.sin

/**
 * L'appareil photo. De face à 0°, il fait le tour du véhicule avec [azimuth], monte avec [elevation] et se penche de
 * [roll]. Il est à [distance] de [target], qui tombe au point ([x], [y]) de l'image, compté depuis son coin en haut à
 * gauche ; à cette distance, une unité du décor mesure [scale] points de l'image.
 *
 * @param fromAzimuth d'où il voit [target] quand il ne regarde pas droit vers elle, avec [fromElevation].
 * @param slant comment l'image penche autour de [target].
 */
internal class Camera3D(
    val azimuth: Double,
    val elevation: Double,
    val distance: Double,
    val target: Vec3,
    val scale: Double,
    val x: Double,
    val y: Double,
    val roll: Double = 0.0,
    val fromAzimuth: Double = azimuth,
    val fromElevation: Double = elevation,
    private val slant: Slant? = null,
) {
    private val forward = toward(azimuth, elevation)
    private val right: Vec3
    private val up: Vec3
    private val focal = scale * distance

    val position: Vec3 = target - toward(fromAzimuth, fromElevation) * distance

    /** Où tomberait [target] si elle n'était pas ramenée en ([x], [y]). */
    private val aimX: Double
    private val aimY: Double

    init {
        val level = forward.cross(Vec3(0.0, 0.0, 1.0)).normalized()
        val above = level.cross(forward)
        right = level * cos(roll * RADIANS) + above * sin(roll * RADIANS)
        up = above * cos(roll * RADIANS) - level * sin(roll * RADIANS)
        val aim = target - position
        aimX = right.dot(aim) / forward.dot(aim)
        aimY = up.dot(aim) / forward.dot(aim)
    }

    /** Où tombe un point du décor, à droite et en dessous de [target], en points de l'image. */
    fun offset(point: Vec3): Pair<Double, Double> {
        val seen = point - position
        val depth = forward.dot(seen)
        return focal * (right.dot(seen) / depth - aimX) to -focal * (up.dot(seen) / depth - aimY)
    }

    /** Du décor à une image de [width] sur [height] points. */
    fun view(width: Double, height: Double): Matrix4 {
        val across = 2 * focal / width
        val upward = 2 * focal / height
        val image = Matrix4(
            doubleArrayOf(
                across, 0.0, across * aimX - (2 * x / width - 1), 0.0,
                0.0, upward, upward * aimY - (1 - 2 * y / height), 0.0,
                0.0, 0.0, -(FAR + NEAR) / (FAR - NEAR), -2 * FAR * NEAR / (FAR - NEAR),
                0.0, 0.0, -1.0, 0.0
            )
        ) * Matrix4(
            doubleArrayOf(
                right.x, right.y, right.z, -right.dot(position),
                up.x, up.y, up.z, -up.dot(position),
                -forward.x, -forward.y, -forward.z, forward.dot(position),
                0.0, 0.0, 0.0, 1.0
            )
        )
        return slant?.let { tilting(it, width, height) * image } ?: image
    }

    /** Penche une image de [width] sur [height] points, qui va de -1 à 1 dans les deux sens. */
    private fun tilting(slant: Slant, width: Double, height: Double): Matrix4 {
        val centerX = 2 * x / width - 1
        val centerY = 1 - 2 * y / height
        val c = slant.c * height / width
        val b = slant.b * width / height
        return Matrix4(
            doubleArrayOf(
                slant.a, c, 0.0, centerX - slant.a * centerX - c * centerY,
                b, slant.d, 0.0, centerY - b * centerX - slant.d * centerY,
                0.0, 0.0, 1.0, 0.0,
                0.0, 0.0, 0.0, 1.0
            )
        )
    }

    private companion object {
        const val NEAR = 0.3
        const val FAR = 40.0

        fun toward(azimuth: Double, elevation: Double) = Vec3(
            -sin(azimuth * RADIANS) * cos(elevation * RADIANS),
            cos(azimuth * RADIANS) * cos(elevation * RADIANS),
            -sin(elevation * RADIANS)
        )
    }
}

/**
 * Le cadrage d'un dessin ([VehicleDrawing]), haut de [tall] unités, le véhicule tourné de [turn] degrés : de trois quarts, il
 * est à la place exacte de son dessin ; plus on le tourne, plus c'est son milieu qu'on regarde.
 */
internal fun VehicleEntry.drawnCamera(turn: Double, width: Double, height: Double, tall: Double): Camera3D {
    val asDrawn = (1 + cos(turn * RADIANS)) / 2
    val (aim, slideX, slideY) = drawing
    val scale = height / tall
    return Camera3D(
        azimuth = turn - 38, elevation = 13.0, distance = 26.0,
        target = Vec3(0.0, mix(middle, aim, asDrawn), 0.70), scale = scale,
        x = width / 2 + slideX * asDrawn * scale,
        y = height - (VehicleDrawing.HEIGHT / 2 - slideY * asDrawn) * scale
    )
}
