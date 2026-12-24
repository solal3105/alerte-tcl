package com.alertetcl.shared.vehicle3d

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/** Départ et arrivée très doux : ni vitesse ni accélération aux deux bouts. */
internal fun smooth(x: Double): Double {
    val u = x.coerceIn(0.0, 1.0)
    return u * u * u * (u * (6 * u - 15) + 10)
}

/** Courbe qui passe par des repères « instant, valeur », dans l'ordre, sans jamais dépasser entre deux repères. */
internal fun keys(t: Double, vararg points: Double): Double {
    val last = points.size / 2 - 1
    fun time(i: Int) = points[2 * i]
    fun value(i: Int) = points[2 * i + 1]
    if (t <= time(0)) return value(0)
    if (t >= time(last)) return value(last)
    var i = 0
    while (t > time(i + 1)) i++
    fun slope(j: Int) = (value(j + 1) - value(j)) / (time(j + 1) - time(j))
    fun tangent(j: Int): Double {
        if (j == 0 || j == last) return 0.0
        val a = slope(j - 1)
        val b = slope(j)
        if (a * b <= 0) return 0.0
        val before = time(j) - time(j - 1)
        val after = time(j + 1) - time(j)
        val w1 = 2 * after + before
        val w2 = after + 2 * before
        return (w1 + w2) / (w1 / a + w2 / b)
    }
    val h = time(i + 1) - time(i)
    val u = (t - time(i)) / h
    val u2 = u * u
    val u3 = u2 * u
    return value(i) * (2 * u3 - 3 * u2 + 1) + h * tangent(i) * (u3 - 2 * u2 + u) + value(i + 1) * (3 * u2 - 2 * u3) + h * tangent(i + 1) * (u3 - u2)
}

/** Un bond : une vraie parabole entre deux instants, zéro ailleurs. */
internal fun hop(t: Double, from: Double, to: Double, height: Double): Double {
    val u = (t - from) / (to - from)
    return if (u <= 0 || u >= 1) 0.0 else 4 * height * u * (1 - u)
}

/** Un bond suivi d'un petit rebond. */
internal fun bounce(t: Double, from: Double, height: Double, duration: Double) =
    hop(t, from, from + duration, height) + hop(t, from + duration, from + duration * 1.55, height * 0.28)

/** De 0 à 1 puis de 1 à 0, avec des bords doux. */
internal fun window(t: Double, from: Double, to: Double, rise: Double = 0.15, fall: Double = rise) =
    smooth((t - from) / rise) * smooth((to - t) / fall)

/** Un balancement régulier, [frequency] fois par seconde. */
internal fun wave(t: Double, frequency: Double, phase: Double = 0.0) = sin(2 * PI * (t * frequency + phase))

/** Un balancement qui part d'un coup à [from], se calme à la vitesse [damping] et s'éteint pour de bon à [end]. */
internal fun sway(t: Double, from: Double, frequency: Double, damping: Double, end: Double) =
    if (t < from) 0.0 else exp(-(t - from) * damping) * sin(2 * PI * frequency * (t - from)) * (1 - smooth((t - end + 0.9) / 0.9))

/** Un objet mou étiré ([amount] positif) ou écrasé, sans changer de volume. */
internal fun stretched(amount: Double): Vec3 {
    val side = 1 / sqrt(1 + amount)
    return Vec3(side, side, 1 + amount)
}

/** Un ressort : il rejoint sa cible en oscillant [frequency] fois par seconde, et se calme d'autant plus vite que [damping] est grand. */
internal class Spring(frequency: Double, private val damping: Double) {
    private val pulse = 2 * PI * frequency
    var position = 0.0
    var speed = 0.0

    fun step(target: Double, push: Double = 0.0, dt: Double) {
        speed += (-pulse * pulse * (position - target) - 2 * damping * pulse * speed + push) * dt
        position += speed * dt
    }
}
