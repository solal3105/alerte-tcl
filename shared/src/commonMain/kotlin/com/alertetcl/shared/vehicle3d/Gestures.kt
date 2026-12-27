package com.alertetcl.shared.vehicle3d

import kotlin.math.abs
import kotlin.math.floor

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
