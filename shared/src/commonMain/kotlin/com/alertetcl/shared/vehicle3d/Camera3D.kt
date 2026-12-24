package com.alertetcl.shared.vehicle3d

import kotlin.math.cos
import kotlin.math.sin

/**
 * L'appareil photo, tourné vers [target] : de face à 0°, il fait le tour du véhicule avec [azimuth] et monte avec
 * [elevation]. [focal] se compte en millimètres, comme sur un appareil dont l'image fait 36 mm. [slideX] et [slideY]
 * font glisser l'image vers la droite et vers le bas, dans la mesure du décor autour de [target].
 */
internal class Camera3D(
    azimuth: Double,
    elevation: Double,
    private val distance: Double,
    target: Vec3,
    private val focal: Double,
    private val slideX: Double = 0.0,
    private val slideY: Double = 0.0,
) {
    private val forward = Vec3(
        -sin(azimuth * RADIANS) * cos(elevation * RADIANS),
        cos(azimuth * RADIANS) * cos(elevation * RADIANS),
        -sin(elevation * RADIANS)
    )
    private val right = forward.cross(Vec3(0.0, 0.0, 1.0)).normalized()
    private val up = right.cross(forward)

    val position: Vec3 = target - forward * distance

    /** Du décor à l'écran ; le plus petit côté de l'image montre toujours la même chose. */
    fun view(width: Double, height: Double): Matrix4 {
        val zoom = focal / 18
        val across = zoom * minOf(1.0, height / width)
        val upward = zoom * minOf(1.0, width / height)
        val depth = -(FAR + NEAR) / (FAR - NEAR)
        return Matrix4(
            doubleArrayOf(
                across, 0.0, -across * slideX / distance, 0.0,
                0.0, upward, upward * slideY / distance, 0.0,
                0.0, 0.0, depth, -2 * FAR * NEAR / (FAR - NEAR),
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
    }

    private companion object {
        const val NEAR = 0.3
        const val FAR = 40.0
    }
}
