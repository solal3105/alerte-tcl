package com.alertetcl.shared.vehicle3d

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// Les petites scènes : lui et un seul objet, toujours à la même place, et chaque fois une histoire à deux ; puis les jours de fête.
// Les objets bougent d'après la même horloge que lui.

/** Il saute à pieds joints, l'épingle s'envole ; il la suit des yeux et dit oui de la tête quand elle retombe. */
internal fun Channels.locate(t: Double) {
    together(t, 5.0)
    squash += keys(t, 0.62, 0.0,  0.90, -0.15,  0.97, -0.14,  1.07, 0.13,  1.22, 0.02,  1.34, 0.04,  1.41, 0.02,  1.49, -0.15,
        1.64, 0.045,  1.80, -0.012,  1.95, 0.0,  2.36, 0.0,  2.44, -0.03,  2.60, 0.012,  2.76, 0.0)
    z += hop(t, 1.03, 1.42, 0.14)
    pitch += keys(t, 0.62, 0.0,  0.90, 5.0,  1.06, -6.0,  1.30, 0.0,  1.42, 3.0,  1.52, 4.0,  1.90, -7.0,  2.10, -6.0,  2.40, 2.0,
        2.58, -1.0,  2.70, 0.0,  2.86, 7.0,  3.04, -2.5,  3.22, 6.0,  3.42, -1.0,  3.60, 0.0)
    topPitch += keys(t, 2.72, 0.0,  2.90, 4.0,  3.08, -1.0,  3.26, 3.5,  3.46, 0.0)
    turn += keys(t, 0.46, 0.0,  0.80, 3.0,  1.44, 4.0,  1.80, 7.0,  2.45, 7.0,  2.80, 0.0,  3.5, -2.0,  4.2, 0.0)
    lean += keys(t, 0.5, 0.0,  0.9, 2.0,  1.40, 0.0,  1.9, -4.0,  2.2, -3.0,  2.5, 1.0,  2.9, -3.0,  3.6, -3.0,  4.2, 0.0)
    raiseLids(keys(t, 1.56, 0.0,  1.66, 9.0,  2.40, 8.0,  2.54, 0.0))
    look(t, 0.0, 3.0, 2.0,  0.42, 16.0, -4.0,  0.98, 3.0, 2.0,  1.52, 16.0, 4.0,  1.70, 15.0, 15.0,  2.12, 16.0, 7.0,  2.34, 16.0, -5.0,
        2.76, 3.0, 2.0)
    blink(t, 0.38)
    blink(t, 2.72)
    eyes(EyeShape.HAPPY, keys(t, 2.84, 0.0,  2.95, 1.0,  3.70, 1.0,  3.84, 0.0))
    eyes(EyeShape.SQUINT, keys(t, 0.72, 0.0,  0.86, 0.6,  1.0, 0.6,  1.08, 0.0))
    speak(t, 0.11, 0.0 to Channels.OPEN_SMILE, 0.66 to Mouth(flat = 0.6, smirk = 0.4), 1.0 to Mouth(big = 1.05), 1.54 to Mouth(round = 0.8,
        big = 0.2), 2.40 to Mouth(big = 0.8, smile = 0.2), 2.84 to Mouth(big = 1.0), 3.80 to Channels.OPEN_SMILE)
}

internal fun locateProps(t: Double): List<PropPose> {
    val e = keys(t, 1.40, 0.0,  1.50, -0.22,  1.60, 0.16,  1.84, 0.0,  2.24, 0.06,  2.36, -0.18,  2.48, 0.08,  2.62, -0.04,  2.76, 0.0)
    val spin = 720.0 * smooth((t - 1.52) / 0.92)
    return listOf(PropPose(Prop.PIN, Vec3(0.0, 0.0, spin), Vec3(0.0, 0.0, bounce(t, 1.52, 0.46, 0.80)), stretch = stretched(e)))
}

/** Il recule en clignotant, se gare, frôle le panneau, et le panneau fait un tour sur lui-même. */
internal fun Channels.park(t: Double) {
    together(t, 5.2)
    val back = keys(t, 0.90, 0.0,  1.46, 0.30,  1.78, 0.30,  2.34, -0.02,  2.62, 0.0)
    y += back
    wheels += Skeleton.rolled(back)
    x += keys(t, 1.80, 0.0,  2.32, 0.06,  2.60, -0.01,  2.9, 0.0)
    turn += keys(t, 0.46, 0.0,  0.80, -9.0,  1.42, -8.0,  1.72, 5.0,  2.10, 4.0,  2.50, 1.0,  2.95, 5.0,  3.45, -3.0,  4.2, -2.0,
        4.8, 0.0)
    topTurn += keys(t, 0.44, 0.0,  0.70, -5.0,  1.34, -5.0,  1.64, 3.0,  2.6, 3.0,  3.2, -1.0,  4.2, -1.0,  4.7, 0.0)
    lean += keys(t, 0.46, 0.0,  0.80, -5.0,  1.46, -4.0,  1.78, 2.0,  2.30, 7.0,  2.50, -5.0,  2.70, -3.0,  3.05, -3.5,  3.35, -8.0,
        4.1, -7.0,  4.65, 0.0)
    pitch += keys(t, 0.86, 0.0,  1.02, 2.6,  1.28, 0.4,  1.50, -2.8,  1.70, 0.5,  1.94, -2.4,  2.16, 0.4,  2.38, 6.0,  2.58, -2.0,
        2.78, 0.6,  2.95, 0.0)
    squash += keys(t, 2.18, 0.0,  2.36, -0.035,  2.56, 0.03,  2.76, 0.008,  3.10, 0.0,  3.20, -0.04,  3.40, 0.022,  3.60, 0.0)
    lamp += 0.24 * window(t, 0.94, 1.56, 0.03) * max(0.0, wave(t - 0.94, 4.9))
    eyes(EyeShape.SQUINT, keys(t, 1.70, 0.0,  1.84, 0.72,  2.26, 0.72,  2.36, 0.0), Side.LEFT)
    raiseLids(keys(t, 2.34, 0.0,  2.42, 8.0,  2.96, 8.0,  3.10, 0.0))
    look(t, 0.0, 3.0, 2.0,  0.42, -18.0, 5.0,  1.60, 16.0, 9.0,  3.06, 3.0, 2.0)
    blink(t, 0.38)
    blink(t, 1.56)
    blink(t, 3.02)
    eyes(EyeShape.HAPPY, keys(t, 3.26, 0.0,  3.38, 1.0,  4.16, 1.0,  4.30, 0.0))
    speak(t, 0.13, 0.0 to Channels.OPEN_SMILE, 0.50 to Mouth(smile = 1.0), 1.66 to Mouth(smirk = 0.55, flat = 0.45), 2.34 to Mouth(round = 1.0),
        3.10 to Mouth(big = 1.05), 4.25 to Channels.OPEN_SMILE)
}

internal fun parkProps(t: Double) = listOf(
    PropPose(
        Prop.PARKING_SIGN,
        rotation = Vec3(0.0, 6.0 * sway(t, 2.34, 2.4, 3.2, 4.0), keys(t, 2.33, 0.0,  2.90, 372.0,  3.08, 354.0,  3.26, 362.0,  3.44, 360.0))
    )
)

/** Le vélo se cabre ; il veut faire pareil, retombe lourdement, et la secousse fait sauter le vélo. */
internal fun Channels.bikes(t: Double) {
    together(t, 5.6)
    val e = window(t, 2.66, 3.16, 0.08, 0.06)
    pitch += keys(t, 0.46, 0.0,  0.70, 2.2,  1.02, 1.6,  1.24, -2.0,  1.60, -1.0,  1.95, 0.0,  2.06, 0.0,  2.36, 6.5,  2.46, 6.0,
        2.74, -15.5,  2.95, -13.5,  3.12, -14.5,  3.32, 4.0,  3.46, -1.8,  3.62, 0.7,  3.78, 0.0) + e * 0.7 * wave(t, 10.0)
    squash += keys(t, 1.06, 0.0,  1.22, 0.022,  1.50, 0.010,  1.70, 0.0,  2.06, 0.0,  2.36, -0.11,  2.46, -0.10,  2.68, 0.065,
        2.95, 0.035,  3.18, 0.02,  3.33, -0.13,  3.47, 0.045,  3.62, -0.012,  3.78, 0.0)
    y += keys(t, 2.10, 0.0,  2.40, 0.05,  2.74, -0.03,  3.15, -0.02,  3.40, 0.0)
    turn += keys(t, 0.48, 0.0,  0.80, 7.0,  1.76, 7.0,  2.10, -4.0,  3.20, -3.0,  3.62, 5.0,  3.95, -1.0,  4.7, -1.0,  5.2, 0.0)
    topTurn += keys(t, 0.46, 0.0,  0.70, 4.0,  1.74, 4.0,  2.02, -2.0,  3.2, -2.0,  3.6, 3.0,  4.0, 0.0)
    lean += keys(t, 0.48, 0.0,  0.80, 5.0,  1.76, 5.0,  2.10, -3.0,  3.20, -2.0,  3.55, 3.0,  3.95, -8.0,  4.6, -7.0,
        5.15, 0.0) + e * 0.5 * wave(t, 8.3, 0.3)
    trailerPitch += keys(t, 3.28, 0.0,  3.40, 2.2,  3.56, 0.0)
    eyes(EyeShape.SQUINT, keys(t, 2.10, 0.0,  2.26, 0.9,  3.18, 0.9,  3.28, 0.0))
    raiseLids(keys(t, 1.02, 0.0,  1.14, 8.0,  1.66, 8.0,  1.80, 0.0,  3.28, 0.0,  3.36, 8.0,  3.72, 8.0,  3.82, 0.0))
    look(t, 0.0, 3.0, 2.0,  0.42, 16.0, -10.0,  1.06, 16.0, -5.0,  1.56, 16.0, -10.0,  1.92, 3.0, 2.0,  2.38, -2.0, 9.0,
        3.40, 16.0, -9.0,  3.84, 3.0, 2.0)
    blink(t, 0.40)
    blink(t, 1.88)
    blink(t, 3.80)
    eyes(EyeShape.HAPPY, keys(t, 3.92, 0.0,  4.04, 1.0,  4.72, 1.0,  4.86, 0.0))
    speak(t, 0.12, 0.0 to Channels.OPEN_SMILE, 1.04 to Mouth(round = 0.75, big = 0.25), 1.88 to Mouth(big = 1.0), 2.12 to Mouth(flat = 1.0),
        3.28 to Mouth(round = 1.1, small = -0.1), 3.86 to Mouth(big = 1.05), 4.80 to Channels.OPEN_SMILE)
}

internal fun bikesProps(t: Double): List<PropPose> {
    val rear = keys(t, 0.92, 0.0,  1.02, -1.5,  1.26, 13.0,  1.46, 13.5,  1.66, 0.0,  1.74, 2.2,  1.86, 0.0) + 3.2 * sway(t, 3.40, 4.2, 5.0, 4.6)
    val lift = 0.285 * sin(abs(rear) * RADIANS) + bounce(t, 3.33, 0.10, 0.28)
    return listOf(PropPose(Prop.BIKE_RACK), PropPose(Prop.BIKE, rotation = Vec3(0.0, -rear, 0.0), translation = Vec3(0.0, 0.0, lift)))
}

/** Le scooter fait vroum, il lui répond, puis ils prennent les virages ensemble. */
internal fun Channels.scooter(t: Double) {
    together(t, 5.6)
    val first = window(t, 2.02, 2.36, 0.05, 0.14)
    val second = window(t, 2.48, 3.04, 0.05, 0.22)
    val v = 0.75 * first + second
    val s = scooterBend(t)
    lean += v * 0.9 * wave(t, 14.0) + 8.5 * s + keys(t, 0.46, 0.0,  0.80, 5.0,  1.76, 5.0,  2.04, -1.0,  3.0, -2.0,  3.3, 0.0)
    turn += 5.0 * s + keys(t, 0.46, 0.0,  0.80, 7.0,  1.76, 7.0,  2.04, -2.0,  3.0, -2.0,  3.3, 0.0)
    topTurn += 3.0 * s + keys(t, 0.46, 0.0,  0.72, 3.0,  1.76, 3.0,  2.0, 0.0)
    x += 0.035 * s
    trailerTurn -= 5.0 * s
    pitch += -5.5 * v + keys(t, 1.80, 0.0,  1.98, 3.0,  2.10, 0.0,  2.36, 0.0,  2.46, 2.5,  2.58, 0.0)
    squash += v * 0.010 * wave(t, 12.5) + 0.025 * v + keys(t, 1.80, 0.0,  1.98, -0.05,  2.10, 0.0) - 0.022 * abs(s)
    trailerPitch += v * 1.2 * abs(wave(t, 9.0))
    mastPitch -= 9.0 * v
    mastLean += v * 2.5 * wave(t, 13.0)
    lamp += 0.22 * v
    raiseLids(keys(t, 0.84, 0.0,  0.92, 8.0,  1.70, 8.0,  1.80, 0.0) - 26.0 * v)
    look(t, 0.0, 3.0, 2.0,  0.42, 16.0, -8.0,  1.82, 3.0, 2.0)
    blink(t, 0.40)
    blink(t, 1.80)
    eyes(EyeShape.HAPPY, keys(t, 3.12, 0.0,  3.24, 1.0,  4.66, 1.0,  4.80, 0.0))
    speak(t, 0.08, 0.0 to Channels.OPEN_SMILE, 0.86 to Mouth(round = 0.55, big = 0.45), 1.84 to Mouth(big = 0.8, smile = 0.2),
        2.02 to Mouth(round = 1.15, small = -0.15), 2.32 to Mouth(flat = 0.7, small = 0.3), 2.48 to Mouth(round = 1.3, small = -0.3),
        3.00 to Mouth(big = 1.05), 4.72 to Channels.OPEN_SMILE)
}

internal fun scooterProps(t: Double): List<PropPose> {
    val v = 0.75 * window(t, 0.86, 1.16, 0.06, 0.12) + window(t, 1.26, 1.74, 0.06, 0.2)
    val s = scooterBend(t)
    return listOf(
        PropPose(
            Prop.SCOOTER,
            rotation = Vec3(11.0 * s, -4.5 * v, 0.6 * v * wave(t, 13.0) - 13.0 * s),
            translation = Vec3(0.004 * v * wave(t, 15.0), 0.0, 0.008 * v * abs(wave(t, 11.0)) + 0.02 * v)
        )
    )
}

/** Les virages que le tram et le scooter prennent ensemble. */
private fun scooterBend(t: Double) = keys(t, 3.06, 0.0,  3.42, 1.0,  3.58, 0.95,  4.00, -1.0,  4.14, -0.95,  4.52, 0.55,  4.90, 0.0)

/** Il s'approche du cône, le cône saute ; il rentre la tête d'un coup, et son casque reste en l'air avant de retomber de travers. */
internal fun Channels.roadworks(t: Double) {
    together(t, 5.6)
    lean += keys(t, 0.50, 0.0,  1.40, 7.0,  1.62, 7.5,  1.80, -5.0,  2.10, -4.5,  2.70, -3.0,  2.96, -9.0,  3.14, 5.0,  3.32, -1.0,
        3.60, -8.0,  4.4, -7.0,  5.0, 0.0)
    turn += keys(t, 0.50, 0.0,  1.40, 8.0,  1.62, 8.5,  1.82, -3.0,  2.30, -2.0,  2.90, -5.0,  3.14, 5.0,  3.45, -1.0,  4.4, -1.0,
        5.0, 0.0)
    topTurn += keys(t, 0.46, 0.0,  1.10, 4.0,  1.62, 4.0,  1.80, -1.0,  2.7, 0.0)
    pitch += keys(t, 0.50, 0.0,  1.40, 3.5,  1.60, 4.0,  1.80, -4.5,  2.04, -3.0,  2.16, 0.5,  2.30, -0.5,  2.6, -1.5,  2.90, 0.0,
        3.0, 1.5,  3.2, -1.0,  3.5, 0.0)
    squash += keys(t, 1.58, 0.0,  1.65, 0.03,  1.79, -0.18,  1.90, -0.165,  2.08, -0.16,  2.15, -0.185,  2.32, -0.10,  2.60, -0.02,
        2.80, 0.012,  2.92, 0.0,  3.0, -0.045,  3.14, 0.03,  3.30, 0.0)
    y += keys(t, 0.50, 0.0,  1.40, -0.05,  1.62, -0.05,  1.82, 0.10,  2.70, 0.08,  3.30, 0.0)
    x += keys(t, 0.5, 0.0,  1.4, 0.03,  1.62, 0.03,  1.82, -0.03,  2.7, -0.02,  3.2, 0.0)
    hatLift = keys(t, 1.67, 0.0,  1.80, 0.20,  1.92, 0.215,  2.12, 0.0) + hop(t, 2.12, 2.26, 0.022) + bounce(t, 3.04, 0.07, 0.24)
    hatTilt = keys(t, 1.84, 0.0,  2.12, 15.0,  2.24, 12.5,  2.36, 13.5,  3.02, 13.5,  3.24, -3.0,  3.36, 1.0,  3.48, 0.0)
    lamp += keys(t, 1.66, 0.0,  1.78, 0.24,  2.10, 0.12,  2.40, 0.0)
    mastLean += 6.0 * sway(t, 1.80, 5.0, 3.5, 3.4)
    val aim = keys(t, 0.64, 0.0,  0.84, 1.0,  1.56, 1.0,  1.66, 0.0)
    lowerLid(Side.RIGHT, 28.0, aim)
    slantLid(Side.RIGHT, 8.0 * aim)
    raiseLids(keys(t, 1.62, 0.0,  1.70, 9.0,  2.28, 9.0,  2.40, 0.0))
    look(t, 0.0, 3.0, 2.0,  0.42, 16.0, -8.0,  1.68, 17.0, -2.0,  1.94, 17.0, -7.0,  2.48, 2.0, 17.0,  3.00, 0.0, 2.0,  3.20, 3.0, 2.0)
    blink(t, 0.38)
    blink(t, 2.34)
    blink(t, 2.78)
    eyes(EyeShape.CLOSED, keys(t, 2.96, 0.0,  3.04, 1.0,  3.14, 1.0,  3.24, 0.0))
    eyes(EyeShape.HAPPY, keys(t, 3.50, 0.0,  3.62, 1.0,  4.42, 1.0,  4.56, 0.0))
    speak(t, 0.10, 0.0 to Channels.OPEN_SMILE, 0.62 to Mouth(small = 0.7, smirk = 0.3), 1.63 to Mouth(round = 1.15, small = -0.15),
        2.38 to Mouth(small = 0.6, flat = 0.4), 3.12 to Mouth(big = 0.9, smile = 0.1), 3.52 to Mouth(big = 1.05), 4.52 to Channels.OPEN_SMILE)
}

internal fun roadworksProps(t: Double): List<PropPose> {
    val e = keys(t, 1.34, 0.0,  1.52, -0.24,  1.62, 0.16,  1.76, 0.0,  2.00, 0.04,  2.08, -0.18,  2.20, 0.06,  2.34, -0.03,  2.46, 0.0)
    val tilt = 8.0 * window(t, 1.58, 2.04, 0.1, 0.1) * wave(t - 1.58, 2.17)
    return listOf(PropPose(Prop.CONE, Vec3(0.0, tilt, 0.0), Vec3(0.0, 0.0, bounce(t, 1.56, 0.30, 0.50)), stretch = stretched(e)))
}

/** Il pousse la cloche de l'épaule, elle sonne, et il se balance avec elle. */
internal fun Channels.bell(t: Double) {
    together(t, 5.4)
    val s = 9.0 * window(t, 1.36, 4.3, 0.35, 0.9) * sway(t, 1.18, 1.42, 0.55, 4.4)
    lean += keys(t, 0.48, 0.0,  0.84, -10.0,  0.92, -9.5,  1.10, 9.0,  1.22, 7.5,  1.50, -2.0,  1.80, 0.0) + s
    x += keys(t, 0.48, 0.0,  0.84, -0.05,  0.92, -0.05,  1.10, 0.13,  1.24, 0.10,  1.55, 0.0) + 0.004 * s
    topLean += keys(t, 0.9, 0.0,  1.10, 4.0,  1.3, 1.0,  1.5, 0.0) + 0.35 * s
    turn += keys(t, 0.46, 0.0,  0.80, 5.0,  1.10, 6.0,  1.60, 4.0,  2.2, 0.0) + 0.4 * s
    topTurn += keys(t, 0.46, 0.0,  0.74, 3.0,  1.6, 2.0,  2.2, 0.0)
    squash += keys(t, 0.50, 0.0,  0.84, -0.055,  0.94, -0.05,  1.08, 0.045,  1.20, -0.03,  1.36, 0.02,  1.55, 0.0) - 0.0022 * abs(s)
    pitch += keys(t, 0.5, 0.0,  0.84, 2.0,  1.10, -2.5,  1.5, 0.0)
    mastLean += 15.0 * sway(t, 1.10, 5.2, 3.4, 3.0) + 0.8 * s
    lamp += keys(t, 1.08, 0.0,  1.14, 0.26,  1.34, 0.0,  1.44, 0.0,  1.50, 0.20,  1.70, 0.0)
    raiseLids(keys(t, 1.08, 0.0,  1.16, 8.0,  1.66, 7.0,  1.80, 0.0))
    look(t, 0.0, 3.0, 2.0,  0.42, 16.0, 2.0,  1.90, 3.0, 2.0)
    blink(t, 0.38)
    blink(t, 3.98)
    eyes(EyeShape.SQUINT, keys(t, 0.76, 0.0,  0.90, 0.7,  1.04, 0.7,  1.12, 0.0))
    eyes(EyeShape.HAPPY, keys(t, 1.80, 0.0,  1.93, 1.0,  3.66, 1.0,  3.82, 0.0))
    speak(t, 0.11, 0.0 to Channels.OPEN_SMILE, 0.62 to Mouth(flat = 0.5, smirk = 0.5), 1.08 to Mouth(round = 0.45, big = 0.65),
        1.80 to Mouth(big = 1.05), 3.72 to Channels.OPEN_SMILE)
}

internal fun bellProps(t: Double): List<PropPose> {
    val swing = -25.0 * sway(t, 1.10, 1.42, 0.72, 4.6)
    val at = Vec3(-0.80 * sin(swing * RADIANS), 0.0, 0.80 * (1.0 - cos(swing * RADIANS)) + 0.012 * wave(t, 1.0 / 5.4))
    return listOf(PropPose(Prop.BELL, Vec3(0.0, swing, 0.0), at))
}

/** Il se penche d'un côté puis de l'autre, comme un cycliste dans une descente. */
internal fun Channels.velov(t: Double) {
    breathe(t, 5.0)
    lean += 4.0
    turn += 3.0
    val s = keys(t, 0.92, 0.0,  1.34, 1.0,  1.52, 0.95,  2.00, -1.0,  2.18, -0.95,  2.62, 0.85,  2.76, 0.8,  3.06, 0.0)
    val v = window(t, 0.70, 3.00, 0.3, 0.2)
    lean += 12.5 * s
    turn += 8.0 * s
    topTurn += 3.0 * s
    x += 0.05 * s
    trailerTurn -= 7.0 * s
    trailerLean += 4.0 * s
    pitch += 3.0 * v + keys(t, 2.94, 0.0,  3.08, 3.0,  3.22, -4.0,  3.40, 1.0,  3.6, 0.0)
    squash += -0.030 * v - 0.020 * abs(s) + keys(t, 2.94, 0.0,  3.08, -0.07,  3.20, 0.06,  3.36, 0.0,  3.46, -0.045,  3.60, 0.015,
        3.75, 0.0)
    z += hop(t, 3.16, 3.42, 0.08)
    mastPitch -= 13.0 * v
    hatLift = bounce(t, 3.22, 0.09, 0.28)
    eyes(EyeShape.SQUINT, 0.5 * v)
    eyes(EyeShape.HAPPY, keys(t, 3.14, 0.0,  3.24, 1.0,  4.06, 1.0,  4.20, 0.0))
    look(t, 0.0, 4.0, 3.0,  0.62, 0.0, 2.0,  0.96, 10.0, 0.0,  1.60, -11.0, 0.0,  2.24, 10.0, 0.0,  3.02, 4.0, 3.0)
    blink(t, 0.58)
    blink(t, 4.5)
    speak(t, 0.15, 0.0 to Mouth(big = 0.8, smile = 0.2), 0.74 to Mouth(smirk = 0.5, smile = 0.5), 1.10 to Mouth(big = 1.05),
        4.14 to Mouth(big = 0.8, smile = 0.2))
}

/** Il se penche doucement vers les lumignons et reste un moment à les regarder. */
internal fun Channels.lights(t: Double) {
    together(t, 6.6)
    val k = keys(t, 0.70, 0.0,  1.90, 1.0,  4.40, 1.0,  5.70, 0.0)
    lean += 5.5 * k + 1.2 * k * wave(t, 2.0 / 6.6)
    turn += 7.0 * k
    topTurn += 3.5 * k
    pitch += 3.0 * k
    topPitch += 1.5 * k
    mastLean -= 3.0 * k
    squash += keys(t, 2.30, 0.0,  3.10, 0.038,  3.35, 0.036,  4.20, -0.012,  4.9, 0.0)
    raiseLids(-(16.0 * k))
    look(t, 0.0, 3.0, 2.0,  0.60, 15.0, -11.0,  1.70, 18.0, -8.0,  2.40, 14.0, -12.0,  4.62, 3.0, 2.0)
    blink(t, 0.56, 1.3)
    blink(t, 1.66, 1.3)
    blink(t, 5.6, 1.2)
    eyes(EyeShape.HAPPY, keys(t, 2.90, 0.0,  3.25, 1.0,  4.30, 1.0,  4.56, 0.0))
    speak(t, 0.35, 0.0 to Channels.OPEN_SMILE, 0.70 to Mouth(smile = 1.0), 4.60 to Channels.OPEN_SMILE)
}

internal fun lightsProps(t: Double): List<PropPose> {
    fun lantern(x: Double, y: Double, glass: Int?, delay: Double): PropPose {
        val s = t + delay
        val flame = Vec3(1.0 + 0.10 * wave(s, 15.0 / 6.6), 1.0, 1.0 + 0.16 * wave(s, 22.0 / 6.6) + 0.10 * wave(s, 38.0 / 6.6, 0.3))
        return PropPose(Prop.LANTERN, translation = Vec3(x, y, 0.0), glass = glass, flame = flame)
    }
    return listOf(lantern(-0.05, 0.10, null, 0.0), lantern(0.27, 0.36, 0xFF5A4E, 1.7), lantern(0.31, -0.08, 0x4AAAFF, 3.1))
}

/** Il fait voler son pompon, puis rit : ho, ho, ho. */
internal fun Channels.christmas(t: Double) {
    breathe(t, 5.6)
    lean += 3.0
    turn += 3.0
    fun ho(at: Double) = keys(t, at - 0.02, 0.0,  at + 0.09, -0.085,  at + 0.21, 0.04,  at + 0.34, 0.0)
    val laugh = window(t, 2.66, 3.96, 0.12, 0.25)
    turn += keys(t, 0.72, 0.0,  1.00, -11.0,  1.36, 12.0,  1.70, -7.0,  2.00, 0.0)
    topLean += keys(t, 0.72, 0.0,  1.04, -5.0,  1.40, 6.0,  1.74, -3.0,  2.04, 0.0)
    lean += keys(t, 0.72, 0.0,  1.00, -5.0,  1.36, 5.0,  1.70, -3.0,  2.00, 0.0,  2.6, -1.0,  3.9, -4.0,  4.5, -3.0,  5.1, 0.0)
    pitch += keys(t, 2.02, 0.0,  2.42, -7.0,  2.60, -6.0,
        2.76, 2.0) * (1.0 - smooth((t - 2.7) / 0.3)) - 3.0 * laugh + 2.0 * laugh * max(0.0, wave(t - 2.68, 2.44))
    squash += keys(t, 2.02, 0.0,  2.46, 0.075,  2.62, 0.07,  2.72, 0.0) + ho(2.70) + ho(3.11) + ho(3.52)
    hatLift = hop(t, 2.86, 3.04, 0.045) + hop(t, 3.27, 3.45, 0.045) + hop(t, 3.68, 3.88, 0.055)
    look(t, 0.0, 4.0, 3.0,  0.60, -5.0, 16.0,  1.12, 9.0, 16.0,  1.50, -4.0, 14.0,  1.98, 2.0, 4.0)
    blink(t, 0.56)
    blink(t, 1.95)
    eyes(EyeShape.HAPPY, keys(t, 2.40, 0.0,  2.56, 1.0,  3.98, 1.0,  4.12, 0.0))
    eyes(EyeShape.HAPPY, keys(t, 4.40, 0.0,  4.49, 1.0,  4.90, 1.0,  5.02, 0.0), Side.RIGHT)
    speak(t, 0.09, 0.0 to Mouth(big = 0.8, smile = 0.2), 2.10 to Mouth(small = 0.5, round = 0.5), 2.70 to Mouth(round = 1.35,
        small = -0.35), 2.92 to Mouth(big = 1.0), 3.11 to Mouth(round = 1.35, small = -0.35), 3.33 to Mouth(big = 1.0),
        3.52 to Mouth(round = 1.35, small = -0.35), 3.76 to Mouth(big = 1.08), 4.38 to Mouth(big = 0.6, smirk = 0.4),
        5.0 to Mouth(big = 0.8, smile = 0.2))
}

/** Jour de repos, l'antenne pliée : il ouvre un œil, respire le muguet et referme les yeux. */
internal fun Channels.mayDay(t: Double) {
    breathe(t, 6.6, 1.4)
    fold += 1.0
    lean += 5.0
    turn += 6.0
    pitch += 1.5
    val k = keys(t, 1.10, 0.0,  1.85, 1.0,  3.70, 1.0,  4.70, 0.0)
    lean += 6.0 * k
    turn += 5.0 * k
    topTurn += 4.0 * k
    x += 0.05 * k
    pitch += keys(t, 1.10, 0.0,  1.90, 3.0,  2.02, 3.0,  2.10, 1.4,  2.24, 3.0,  2.36, 1.2,  2.52, 3.0,  3.40, -4.5,  3.64, -4.0,
        4.30, 1.5,  4.9, 0.0)
    squash += keys(t, 2.00, 0.0,  2.10, 0.028,  2.24, 0.012,  2.36, 0.042,  2.52, 0.024,  3.36, 0.085,  3.64, 0.08,  4.30, -0.035,
        4.9, 0.0)
    val o = keys(t, 0.66, 0.0,  0.82, 1.0,  2.48, 1.0,  2.72, 0.0)
    eyes(EyeShape.HAPPY, 1.0 - o)
    look(t, 0.0, 6.0, 0.0,  0.90, 16.0, -8.0,  2.7, 6.0, 0.0)
    blink(t, 1.22)
    speak(t, 0.18, 0.0 to Mouth(smile = 1.0), 0.80 to Mouth(small = 0.7, smile = 0.3), 2.58 to Mouth(smile = 1.0),
        3.70 to Mouth(big = 0.7, smile = 0.3), 4.70 to Mouth(smile = 1.0))
}

internal fun mayDayProps(t: Double): List<PropPose> {
    val sniff = window(t, 2.00, 2.20, 0.06, 0.10) + window(t, 2.27, 2.50, 0.06, 0.12)
    val bend = 4.0 * wave(t, 2.0 / 6.6) - 5.0 * sniff - 5.0 * keys(t, 2.5, 0.0,  3.2, 1.0,  3.6, 1.0,  4.4, 0.0)
    return listOf(PropPose(Prop.LILY_OF_THE_VALLEY, rotation = Vec3(2.0 * wave(t, 1.0 / 6.6, 0.2), bend, 0.0)))
}
