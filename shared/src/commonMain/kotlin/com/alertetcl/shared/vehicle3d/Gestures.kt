package com.alertetcl.shared.vehicle3d

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow

// Le jeu du personnage : chaque geste donne sa posture à l'instant t. Les repères de `keys` se lisent « instant, valeur ».

/** Au repos : il respire, cligne, jette un œil sur le côté. */
internal fun Channels.idle(t: Double) {
    breathe(t, 3.4)
    lean += 1.1 * wave(t, 1.0 / 6.8)
    turn += keys(t, 0.0, 0.0,  2.15, 0.0,  2.55, -5.5,  3.55, -5.0,  4.0, 1.5,  4.6, 0.0,  6.8, 0.0)
    pitch += keys(t, 2.15, 0.0,  2.36, 1.1,  2.6, 0.0,  3.6, 0.0,  3.8, 1.0,  4.05, 0.0)
    look(t, 0.0, 0.0, 0.0,  2.08, -15.0, 5.0,  2.95, -11.0, 8.0,  3.52, 0.0, 0.0)
    mastLean += keys(t, 5.1, 0.0,  5.22, 5.0,  5.42, -2.0,  5.6, 0.0)
    blink(t, 0.9)
    blink(t, 2.05)
    blink(t, 3.5)
    blink(t, 5.35)
    blink(t, 5.62)
    speak(t, 0.2, 0.0 to Mouth(smile = 1.0))
}

/** Il salue avec son essuie-glace. */
internal fun Channels.greet(t: Double) {
    breathe(t, 3.1, 0.6)
    squash += keys(t, 0.0, 0.0,  0.15, -0.075,  0.30, 0.070,  0.42, 0.02,  0.52, -0.055,  0.68, 0.022,  0.86, 0.0,  2.32, 0.0,
        2.50, -0.03,  2.68, 0.008,  2.85, 0.0)
    z += hop(t, 0.20, 0.46, 0.085)
    pitch += keys(t, 0.0, 0.0,  0.15, 4.0,  0.34, -5.0,  0.52, 1.2,  0.72, -1.5,  2.3, -1.5,  2.52, 1.2,  2.8, 0.0)
    lean += keys(t, 0.0, 0.0,  0.15, -3.5,  0.40, 9.5,  0.62, 7.2,  2.25, 7.2,  2.62, -1.2,  2.95, 0.0)
    turn += keys(t, 0.0, 0.0,  0.15, -2.0,  0.42, 5.0,  2.25, 4.0,  2.6, 0.0)
    val s = window(t, 0.50, 2.32, 0.22, 0.25)
    wiper += keys(t, 0.0, 0.0,  0.18, 5.0,  0.46, -40.0,  0.60, -36.0,  2.18, -36.0,  2.42, 4.0,
        2.62, 0.0) + s * 23.0 * wave(t - 0.50, 1.72, 0.5)
    lean += s * 1.7 * wave(t - 0.42, 1.72)
    topTurn += s * 1.4 * wave(t - 0.46, 1.72, 0.5)
    trailerTurn += s * 6.0 * wave(t - 0.50, 1.72)
    mastLean += keys(t, 0.1, 0.0,  0.22, 8.0,  0.46, -16.0,  0.62, -9.0,  2.2, -9.0,  2.55, 3.0,
        2.75, 0.0) + s * 21.0 * wave(t - 0.50, 1.72, 0.5)
    lamp += keys(t, 0.52, 0.0,  0.60, 0.26,  0.72, 0.0,  0.80, 0.0,  0.88, 0.26,  1.02, 0.0)
    speak(t, 0.13, 0.0 to Mouth(smile = 1.0), 0.20 to Mouth(big = 1.06), 0.42 to Mouth(big = 1.0), 2.34 to Mouth(smile = 1.0))
    look(t, 0.0, 0.0, 0.0,  0.12, 0.0, -5.0,  0.24, 2.0, 3.0,  2.3, 0.0, 0.0)
    blink(t, 0.07)
    blink(t, 1.42)
    blink(t, 2.36)
}

/** Deux bonds de joie. */
internal fun Channels.joy(t: Double) {
    squash += keys(t, 0.0, 0.0,  0.20, -0.17,  0.25, -0.16,  0.33, 0.13,  0.50, 0.01,  0.68, 0.05,  0.735, 0.03,  0.80, -0.19,
        0.87, -0.17,  0.945, 0.10,  1.08, 0.0,  1.24, 0.03,  1.30, -0.12,  1.45, 0.045,  1.60, -0.014,  1.75, 0.0)
    z += hop(t, 0.29, 0.75, 0.36) + hop(t, 0.91, 1.26, 0.22)
    pitch += keys(t, 0.0, 0.0,  0.20, 6.0,  0.38, -11.0,  0.55, -4.0,  0.74, 3.0,  0.84, 4.0,  1.0, -8.0,  1.24, 2.0,  1.34, 3.0,
        1.55, -0.8,  1.75, 0.0)
    turn += keys(t, 0.22, 0.0,  0.55, 11.0,  0.86, 9.0,  1.12, -10.0,  1.40, -7.0,  1.80, 0.0)
    lean += keys(t, 0.22, 0.0,  0.50, 4.0,  0.80, 2.0,  1.08, -4.0,  1.32, -2.0,  1.7, 0.0)
    wheels += keys(t, 0.29, 0.0,  0.78, -150.0,  0.92, -160.0,  1.28, -280.0,  1.45, -288.0,  2.4, -288.0)
    mastPitch += keys(t, 0.1, 0.0,  0.22, -5.0,  0.36, 6.0,  0.6, 0.0)
    eyes(EyeShape.HAPPY, keys(t, 0.05, 0.0,  0.17, 1.0,  1.66, 1.0,  1.82, 0.0))
    speak(t, 0.12, 0.0 to Mouth(smile = 1.0), 0.13 to Mouth(big = 1.0), 0.29 to Mouth(big = 1.12, smile = -0.12),
        0.78 to Mouth(big = 0.85, smile = 0.15), 0.92 to Mouth(big = 1.1, smile = -0.1), 1.32 to Mouth(big = 1.0),
        1.95 to Mouth(smile = 1.0))
    wiper += keys(t, 0.28, 0.0,  0.45, -24.0,  0.62, -6.0,  0.80, 0.0,  0.92, 0.0,  1.05, -18.0,  1.22, -4.0,  1.32, 0.0)
}

/** Un fou rire, quand on le touche : il se tord en s'écartant du côté [side]. */
internal fun Channels.laugh(t: Double, side: Side) {
    val c = -side.sign
    val e = window(t, 0.03, 1.55, 0.08, 0.75)
    lean += e * 3.4 * wave(t, 5.1) + keys(t, 0.0, 0.0,  0.13, -6.5 * c,  0.5, -4.5 * c,  1.1, -2.0 * c,  1.6, 0.0)
    turn += keys(t, 0.0, 0.0,  0.13, -5.0 * c,  0.6, -4.0 * c,  1.5, 0.0)
    squash += keys(t, 0.0, 0.0,  0.07, -0.09,  0.2, -0.045,  1.1, -0.02,  1.5, 0.0) + e * 0.022 * abs(wave(t, 5.1))
    pitch += keys(t, 0.0, 0.0,  0.13, -4.0,  0.8, -3.0,  1.5, 0.0) + e * 1.2 * wave(t, 5.1, 0.25)
    z += e * 0.016 * abs(wave(t, 5.1))
    eyes(EyeShape.HAPPY, keys(t, 0.0, 0.0,  0.07, 1.0,  1.36, 1.0,  1.52, 0.0))
    speak(t, 0.10, 0.0 to Mouth(smile = 1.0), 0.05 to Mouth(big = 1.1, smile = -0.1), 0.4 to Mouth(big = 0.95, smile = 0.05),
        1.38 to Mouth(smile = 1.0))
}

/** Un clin d'œil complice, de l'œil [side]. */
internal fun Channels.wink(t: Double, side: Side) {
    val s = -side.sign
    breathe(t, 3.4, 0.5)
    squash += keys(t, 0.0, 0.0,  0.15, -0.035,  0.32, 0.022,  0.5, 0.0,  1.02, 0.0,  1.16, -0.018,  1.35, 0.0)
    lean += s * keys(t, 0.0, 0.0,  0.15, -3.0,  0.36, 8.5,  0.52, 7.0,  1.0, 7.0,  1.35, -0.8,  1.6, 0.0)
    turn += s * keys(t, 0.0, 0.0,  0.15, -3.0,  0.36, 7.0,  1.0, 6.0,  1.4, 0.0)
    pitch += keys(t, 0.0, 0.0,  0.15, 1.5,  0.36, -2.0,  1.0, -1.5,  1.4, 0.0)
    eyes(EyeShape.HAPPY, keys(t, 0.22, 0.0,  0.31, 1.0,  0.92, 1.0,  1.06, 0.0), side)
    raiseLids(keys(t, 0.22, 0.0,  0.31, 4.0,  1.0, 0.0), side.opposite)
    mastLean += s * keys(t, 0.24, 0.0,  0.34, -13.0,  0.50, -5.0,  0.62, -7.0,  1.0, -5.0,  1.2, 0.0)
    speak(t, 0.12, 0.0 to Mouth(smile = 1.0), 0.22 to Mouth(big = 0.55, smirk = 0.45), 1.0 to Mouth(smile = 1.0))
    look(t, 0.0, 0.0, 0.0,  0.1, -4.0, 0.0,  0.24, 3.0, 2.0,  1.0, 0.0, 0.0)
}

/** Il remue le wagon comme un chien remue la queue. */
internal fun Channels.wag(t: Double) {
    val e = window(t, 0.04, 1.35, 0.10, 0.45)
    trailerTurn += e * 13.0 * wave(t, 3.3)
    trailerLean += e * 5.0 * wave(t, 3.3, 0.2)
    turn += e * -2.4 * wave(t, 3.3, 0.06)
    lean += e * 1.4 * wave(t, 3.3, 0.3)
    squash += keys(t, 0.0, 0.0,  0.09, -0.05,  0.22, 0.03,  0.4, 0.0)
    pitch += keys(t, 0.0, 0.0,  0.14, -4.0,  1.1, -2.5,  1.5, 0.0)
    eyes(EyeShape.HAPPY, keys(t, 0.10, 0.0,  0.18, 1.0,  1.30, 1.0,  1.45, 0.0))
    speak(t, 0.10, 0.0 to Mouth(smile = 1.0), 0.05 to Mouth(big = 1.05), 1.35 to Mouth(smile = 1.0))
}

/** On lui a attrapé l'antenne : il sursaute et lève les yeux. */
internal fun Channels.mastTouched(t: Double) {
    squash += keys(t, 0.0, 0.0,  0.08, -0.08,  0.19, 0.07,  0.34, 0.0,  1.5, 0.0)
    z += hop(t, 0.10, 0.30, 0.05)
    mastStretch += keys(t, 0.0, 0.0,  0.10, 0.20,  0.28, -0.05,  0.45, 0.03,  0.6, 0.0)
    pitch += keys(t, 0.0, 0.0,  0.16, -5.0,  0.85, -4.0,  1.2, 0.0)
    raiseLids(keys(t, 0.02, 0.0,  0.10, 8.0,  0.7, 8.0,  0.85, 0.0))
    look(t, 0.0, 0.0, 0.0,  0.06, -3.0, 16.0,  0.85, 0.0, 0.0)
    blink(t, 0.80)
    blink(t, 1.02)
    speak(t, 0.08, 0.0 to Mouth(smile = 1.0), 0.03 to Mouth(round = 0.9, small = 0.1), 0.80 to Mouth(big = 0.7, smile = 0.3),
        1.3 to Mouth(smile = 1.0))
}

/** Il sort du logo : il cligne, regarde autour de lui, nous aperçoit et saute dehors. */
internal fun Channels.wake(t: Double) {
    squash += keys(t, 1.50, 0.0,  1.76, -0.20,  1.83, -0.19,  1.92, 0.17,  2.12, 0.03,  2.42, 0.07,  2.485, 0.03,  2.56, -0.18,
        2.71, 0.055,  2.87, -0.016,  3.0, 0.0)
    z += hop(t, 1.88, 2.50, 0.46)
    pitch += keys(t, 0.60, 0.0,  0.72, 1.4,  0.92, 0.0,  1.50, 0.0,  1.76, 6.5,  1.98, -12.0,  2.25, -5.0,  2.48, 3.0,  2.60, 4.5,
        2.80, -1.2,  3.0, 0.0)
    turn += keys(t, 0.56, 0.0,  0.76, -5.0,  1.04, -4.5,  1.24, 5.0,  1.44, 4.0,  1.62, 0.0,  1.90, 0.0,  2.20, 8.0,  2.50, 5.0,
        2.9, 0.0)
    lean += keys(t, 0.56, 0.0,  0.76, -2.5,  1.04, -2.0,  1.24, 2.5,  1.44, 2.0,  1.62, 0.0)
    wheels += keys(t, 1.88, 0.0,  2.52, -200.0,  3.0, -210.0)
    wiper += keys(t, 1.88, 0.0,  2.08, -26.0,  2.32, -6.0,  2.5, 0.0)
    val range = keys(t, 0.0, 1.0,  0.34, 1.0,  0.52, -0.12,  0.62, 0.04,  0.70, 0.0)
    mastX += -0.10 * range
    mastTilt += -11.0 * range
    mastZ += hop(t, 0.34, 0.50, 0.035)
    mastLean += keys(t, 0.30, 0.0,  0.42, 4.0,  0.56, 0.0,  0.76, -7.0,  1.04, -5.0,  1.24, 7.0,  1.46, 4.0,  1.62, 0.0)
    lamp += keys(t, 1.46, 0.0,  1.56, 0.22,  1.78, 0.05,  2.0, 0.0)
    raiseLids(keys(t, 1.44, 0.0,  1.52, 8.0,  1.72, 8.0,  1.80, 0.0))
    look(t, 0.0, 0.0, 0.0,  0.62, -17.0, 5.0,  1.10, 16.0, 8.0,  1.46, 0.0, 0.0)
    blink(t, 0.30)
    blink(t, 0.56)
    blink(t, 1.05)
    blink(t, 1.42)
    eyes(EyeShape.HAPPY, keys(t, 1.90, 0.0,  2.0, 1.0,  2.62, 1.0,  2.78, 0.0))
    speak(t, 0.10, 0.0 to Mouth(smile = 1.0), 1.45 to Mouth(round = 0.6, big = 0.4), 1.68 to Mouth(big = 1.0), 1.90 to Mouth(big = 1.12,
        smile = -0.12), 2.52 to Mouth(big = 0.9, smile = 0.1))
}

/** La surprise : un sursaut, puis il comprend et sourit. */
internal fun Channels.surprise(t: Double) {
    val v = window(t, 0.34, 1.10, 0.05, 0.2)
    squash += keys(t, 0.0, 0.0,  0.11, -0.13,  0.15, -0.12,  0.235, 0.17,  0.36, 0.075,  0.50, 0.05,  1.05, 0.05,  1.22, -0.05,
        1.42, 0.012,  1.6, 0.0) + v * 0.004 * wave(t, 17.0)
    z += hop(t, 0.18, 0.47, 0.15)
    pitch += keys(t, 0.0, 0.0,  0.11, 4.0,  0.25, -10.0,  0.42, -6.0,  1.05, -5.0,  1.25, 2.0,  1.5, 0.0)
    y += keys(t, 0.17, 0.0,  0.45, 0.10,  1.05, 0.10,  1.5, 0.0)
    mastStretch += keys(t, 0.12, 0.0,  0.17, -0.08,  0.26, 0.24,  0.42, 0.12,  1.0, 0.10,  1.2, 0.0)
    mastLean += v * 2.2 * wave(t, 15.0)
    lamp += keys(t, 0.1, 0.0,  0.24, 0.24,  0.4, 0.16,  1.05, 0.14,  1.25, 0.0)
    eyes(EyeShape.CLOSED, keys(t, 0.02, 0.0,  0.09, 1.0,  0.15, 1.0,  0.21, 0.0))
    raiseLids(keys(t, 0.2, 0.0,  0.26, 8.0,  1.1, 8.0,  1.2, 0.0))
    blink(t, 1.12)
    blink(t, 1.38)
    look(t, 0.0, 0.0, 0.0,  0.16, 0.0, 6.0,  1.15, 0.0, 0.0)
    speak(t, 0.08, 0.0 to Mouth(smile = 1.0), 0.08 to Mouth(small = 1.0), 0.18 to Mouth(round = 1.15, small = -0.15),
        0.32 to Mouth(round = 1.0), 1.16 to Mouth(small = 1.0), 1.42 to Mouth(big = 0.6, smile = 0.4), 2.0 to Mouth(smile = 1.0))
}

/** Tout roule : il danse d'un côté à l'autre. */
internal fun Channels.dance(t: Double) {
    val beat = floor(t * 2.0)
    val u = t * 2.0 - beat
    val s = if (beat % 2.0 == 0.0) 1.0 else -1.0
    val k = keys(u, 0.0, -1.0,  0.42, 1.12,  0.62, 1.0,  1.0, 1.0)
    lean += 8.5 * s * k
    topTurn += 3.0 * s * k
    x += 0.045 * s * k
    squash += keys(u, 0.0, 0.0,  0.14, -0.075,  0.38, 0.042,  0.62, -0.006,  0.8, 0.0,  1.0, 0.0)
    z += hop(u, 0.16, 0.50, 0.055)
    pitch += keys(u, 0.0, -1.0,  0.16, 2.5,  0.42, -4.0,  0.7, -1.0,  1.0, -1.0)
    trailerTurn += -7.0 * s * keys(u, 0.0, -1.0,  0.55, 1.0,  1.0, 1.0)
    wiper += -20.0 + 16.0 * s * keys(u, 0.0, -1.0,  0.45, 1.1,  0.7, 1.0,  1.0, 1.0)
    mastLean += -5.0 * s * k
    eyes(EyeShape.HAPPY, keys(t, 0.0, 1.0,  0.90, 1.0,  1.04, 0.0,  1.90, 0.0,  2.0, 1.0))
    speak(t, 0.1, 0.0 to Mouth(big = 1.0), 1.0 to Mouth(big = 0.5, smile = 0.5), 1.92 to Mouth(big = 1.0))
}

/** Il arrive en roulant, freine, et plonge du nez. */
internal fun Channels.arrive(t: Double) {
    val braking = ((t - 0.95) / 0.42).coerceIn(0.0, 1.0)
    val distance = if (t < 0.95) 0.966 + 4.6 * (0.95 - t) else 0.966 * (1.0 - braking).pow(2)
    y += distance
    wheels += Skeleton.rolled(distance)
    val shake = if (t < 0.95) 1.0 else 0.0
    pitch += keys(t, 0.0, 1.5,  0.92, 1.5,  1.18, 9.0,  1.40, 9.5,  1.60, -4.0,  1.80, 1.6,  2.0, 0.0) + shake * 0.8 * wave(t, 5.0)
    squash += keys(t, 0.0, 0.0,  0.95, 0.0,  1.25, -0.05,  1.42, -0.06,  1.60, 0.035,  1.80, -0.01,  2.0, 0.0)
    trailerPitch += keys(t, 1.0, 0.0,  1.28, 4.5,  1.42, 4.0,  1.60, 0.0,  1.72, 1.0,  1.82, 0.0)
    mastPitch += keys(t, 0.0, -16.0,  0.92, -16.0,  1.15, 14.0,  1.40, 18.0,  1.60, -9.0,  1.80, 5.0,
        2.0, 0.0) + shake * 2.0 * wave(t, 6.0)
    wiper += keys(t, 1.1, 0.0,  1.36, -9.0,  1.6, 3.0,  1.75, 0.0)
    eyes(EyeShape.SQUINT, keys(t, 1.0, 0.0,  1.12, 0.9,  1.42, 0.9,  1.58, 0.0))
    blink(t, 1.75)
    blink(t, 2.02)
    speak(t, 0.12, 0.0 to Mouth(big = 0.8, smile = 0.2), 1.02 to Mouth(flat = 0.7, round = 0.3), 1.55 to Mouth(big = 1.0),
        2.4 to Mouth(smile = 1.0))
}

/** Il bâille, lutte un peu, puis s'endort. */
internal fun Channels.fallAsleep(t: Double) {
    squash += keys(t, 0.0, 0.0,  0.55, 0.055,  1.0, 0.045,  1.35, -0.03,  1.7, -0.01,  2.4, -0.035,  2.52, 0.012,  2.72, 0.0,
        3.5, -0.03,  4.3, -0.022)
    pitch += keys(t, 0.0, 0.0,  0.55, -6.0,  1.0, -5.0,  1.4, 1.5,  2.0, 2.0,  2.42, 5.5,  2.55, -1.5,  2.75, 0.0,  3.5, 5.0,
        3.75, 4.2,  4.3, 4.5)
    lean += keys(t, 1.4, 0.0,  2.42, 3.0,  2.6, 0.0,  3.5, 3.4,  4.3, 3.0)
    topPitch += keys(t, 2.7, 0.0,  3.5, 3.0,  4.3, 3.0)
    topLean += keys(t, 2.7, 0.0,  3.5, 4.0,  4.3, 4.0)
    eyes(EyeShape.SQUINT, keys(t, 0.12, 0.0,  0.5, 0.9,  1.0, 0.9,  1.35, 0.0))
    eyes(EyeShape.ASLEEP, keys(t, 1.45, 0.0,  1.75, 0.42,  2.0, 0.46,  2.38, 1.0,  2.46, 1.0,  2.55, 0.18,  2.75, 0.30,  3.30, 1.0,
        4.3, 1.0))
    speak(t, 0.28, 0.0 to Mouth(smile = 1.0), 0.12 to Mouth(round = 1.35, small = -0.35), 1.05 to Mouth(small = 1.0))
    fold += keys(t, 2.75, 0.0,  3.0, 0.38,  3.12, 0.34,  3.42, 0.80,  3.54, 0.75,  3.80, 1.05,  3.92, 0.97,  4.1, 1.0)
    nightcap += keys(t, 3.3, 0.0,  3.301, 0.001) + ((t - 3.301) / 0.80).coerceIn(0.0, 1.0)
    look(t, 0.0, 0.0, 0.0,  0.2, 0.0, 8.0,  1.1, 0.0, -4.0,  2.5, 0.0, 3.0,  2.9, 0.0, -6.0)
}

/** Il dort, l'antenne couchée et le bonnet de nuit sur la tête. */
internal fun Channels.sleep(t: Double) {
    val k = keys(t, 0.0, 0.0,  1.55, 1.0,  1.95, 1.0,  3.9, 0.0,  4.4, 0.0)
    squash += -0.024 + 0.044 * k
    pitch += 4.5 - 1.1 * k
    lean += 3.0
    topPitch += 3.0 - 2.2 * k
    topLean += 4.0
    eyes(EyeShape.ASLEEP, 1.0)
    fold += 1.0 - 0.035 * k
    nightcap = 1.0
    val q = window(t, 1.9, 3.9, 0.35, 0.6)
    say(Mouth(small = 1.0), 1.0 - 0.45 * q)
    say(Mouth(round = 1.0), 0.45 * q)
    lookY -= 6.0
}

/** Réveil : l'antenne se redresse d'un coup, il s'étire et s'ébroue. */
internal fun Channels.wakeUp(t: Double) {
    val e = window(t, 1.12, 1.78, 0.10, 0.35)
    fold += keys(t, 0.0, 1.0,  0.10, 1.06,  0.24, -0.06,  0.34, 0.02,  0.42, 0.0)
    squash += keys(t, 0.0, -0.024,  0.12, -0.07,  0.26, 0.035,  0.45, 0.0,  0.62, -0.05,  0.86, 0.105,  1.02, 0.095,  1.18, -0.05,
        1.8, -0.01,  2.0, 0.015,  2.2, 0.0)
    pitch += keys(t, 0.0, 4.5,  0.12, 6.0,  0.28, -3.0,  0.55, 2.5,  0.86, -8.0,  1.02, -7.0,  1.2, 3.0,  1.8, 2.0,  2.05, 0.0)
    lean += keys(t, 0.0, 3.0,  0.28, 0.0)
    topPitch += keys(t, 0.0, 3.0,  0.28, 0.0)
    topLean += keys(t, 0.0, 4.0,  0.28, 0.0)
    turn += e * 8.5 * wave(t - 1.12, 4.2)
    topTurn += e * 4.0 * wave(t - 1.16, 4.2)
    lean += e * 3.0 * wave(t - 1.12, 4.2, 0.2)
    eyes(EyeShape.ASLEEP, keys(t, 0.0, 1.0,  0.13, 1.0,  0.21, 0.1,  0.40, 0.2,  0.55, 0.0))
    eyes(EyeShape.SQUINT, keys(t, 0.55, 0.0,  0.75, 1.0,  1.0, 1.0,  1.1, 0.0))
    eyes(EyeShape.CLOSED, keys(t, 1.08, 0.0,  1.15, 1.0,  1.62, 1.0,  1.76, 0.0))
    blink(t, 1.95)
    blink(t, 2.2)
    nightcap = 1.0 + ((t - 1.16) / 0.62).coerceIn(0.0, 1.0)
    speak(t, 0.12, 0.0 to Mouth(small = 1.0), 0.12 to Mouth(round = 1.0), 0.38 to Mouth(small = 1.0), 0.62 to Mouth(round = 1.4,
        small = -0.4), 1.08 to Mouth(flat = 1.0), 1.8 to Mouth(big = 0.7, smile = 0.3), 2.45 to Mouth(smile = 1.0))
    look(t, 0.0, 0.0, -6.0,  0.18, 0.0, 6.0,  0.5, 0.0, 0.0)
}

/** Il cherche, d'un côté puis de l'autre. */
internal fun Channels.search(t: Double) {
    breathe(t, 2.6, 0.8)
    turn += keys(t, 0.0, 12.0,  0.10, 12.5,  0.55, -14.0,  0.75, -12.5,  2.60, -12.5,  2.70, -13.0,  3.15, 14.0,  3.35, 12.5,  5.2, 12.0)
    pitch += keys(t, 0.0, -1.0,  0.12, 1.0,  0.32, 5.0,  0.6, -2.0,  2.6, -2.0,  2.72, 1.0,  2.92, 5.0,  3.2, -2.0,  5.0, -2.0,
        5.2, -1.0)
    lean += keys(t, 0.0, 5.0,  0.12, 5.0,  0.55, -6.0,  2.6, -5.0,  3.15, 6.0,  5.2, 5.0)
    y += keys(t, 0.0, -0.02,  0.32, 0.03,  0.6, -0.05,  2.6, -0.05,  2.92, 0.03,  3.2, -0.05,  5.2, -0.02)
    squash += keys(t, 0.0, 0.0,  0.32, -0.045,  0.58, 0.02,  0.8, 0.0,  2.6, 0.0,  2.92, -0.045,  3.18, 0.02,  3.4, 0.0,  5.2, 0.0)
    look(t, 0.0, 15.0, 8.0,  0.02, -19.0, 6.0,  1.15, -10.0, 14.0,  1.75, -21.0, 3.0,  2.62, 19.0, 6.0,  3.75, 10.0, 14.0,
        4.4, 21.0, 3.0,  5.15, 15.0, 8.0)
    mastLean += keys(t, 0.0, 9.0,  0.4, -14.0,  0.65, -10.0,  2.6, -10.0,  3.0, 14.0,  3.25, 10.0,  5.2, 9.0)
    val k = keys(t, 0.0, 0.0,  0.4, 1.0,  2.6, 1.0,  2.95, 0.0)
    lowerLid(Side.RIGHT, 26.0, k)
    slantLid(Side.RIGHT, 8.0 * k)
    lowerLid(Side.LEFT, 26.0, 1.0 - k)
    slantLid(Side.LEFT, 8.0 * (1.0 - k))
    blink(t, 0.06)
    blink(t, 2.66)
    blink(t, 4.1)
    speak(t, 0.18, 0.0 to Mouth(small = 0.4, flat = 0.6), 1.2 to Mouth(round = 0.35, flat = 0.65), 1.8 to Mouth(small = 0.4, flat = 0.6),
        3.8 to Mouth(round = 0.35, flat = 0.65), 4.4 to Mouth(small = 0.4, flat = 0.6))
}

/** L'antenne tombe : il n'a plus de réseau, essaie de la relever, soupire. */
internal fun Channels.lost(t: Double) {
    val e = window(t, 1.55, 2.62, 0.35, 0.05)
    mastPitch += keys(t, 0.0, 58.0,  1.3, 58.0,  1.5, 60.0,  2.25, 20.0,  2.60, 13.0,  2.68, 14.0,  2.86, 64.0,  2.96, 50.0,
        3.08, 61.0,  3.18, 55.0,  3.3, 58.0,  5.0, 58.0) + e * 1.6 * wave(t, 13.0)
    mastLean += 11.0 + e * 2.0 * wave(t, 11.0)
    fold += 0.10
    squash += keys(t, 0.0, -0.03,  1.4, -0.028,  2.3, 0.045,  2.62, 0.05,  2.9, -0.055,  3.1, -0.03,  3.5, 0.012,  3.9, 0.02,
        4.6, -0.045,  5.0, -0.03)
    pitch += keys(t, 0.0, 4.5,  1.4, 4.0,  2.3, -3.0,  2.62, -3.5,  2.9, 6.0,  3.4, 3.0,  3.9, 2.0,  4.6, 5.5,  5.0, 4.5)
    lean += keys(t, 0.0, -4.0,  1.4, -4.0,  2.4, 0.0,  2.65, 0.0,  3.0, -5.0,  5.0, -4.0)
    topPitch += keys(t, 0.0, 4.0,  1.4, 4.0,  2.4, -2.0,  2.65, -2.0,  3.0, 5.0,  5.0, 4.0)
    val sad = keys(t, 0.0, 1.0,  1.4, 1.0,  2.1, 0.25,  2.65, 0.2,  2.9, 1.0,  5.0, 1.0)
    for (side in Side.entries) {
        lowerLid(side, 27.0, sad)
        slantLid(side, mix(5.0, 17.0, sad))
    }
    blink(t, 0.7)
    blink(t, 2.78)
    blink(t, 4.0)
    look(t, 0.0, 0.0, -8.0,  1.45, 0.0, 13.0,  2.80, 0.0, -9.0,  4.95, 0.0, -8.0)
    speak(t, 0.22, 0.0 to Mouth(sad = 1.0), 1.6 to Mouth(small = 0.4, flat = 0.6), 2.76 to Mouth(round = 1.0), 3.05 to Mouth(sad = 1.0))
}
