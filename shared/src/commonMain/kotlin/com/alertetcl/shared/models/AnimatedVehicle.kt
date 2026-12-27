package com.alertetcl.shared.models

import com.alertetcl.shared.geo.LatLng
import com.alertetcl.shared.geo.StreetRide
import com.alertetcl.shared.geo.StreetRoutes
import com.alertetcl.shared.geo.fastDistance2D
import com.alertetcl.shared.util.easeOutQuad

/**
 * Un véhicule de la carte entre deux positions reçues : la carte demande où il est à un instant donné ([placeAt]), en
 * secondes.
 *
 * De loin, il glisse tout droit en cinq secondes. Quand la carte montre les rues, il les suit ([StreetRide]).
 */
class AnimatedVehicle(initial: Vehicle, now: Double) {
    var currentVehicle: Vehicle = initial
        private set

    private var source = StreetRide.Place(initial.coordinate, initial.bearing)
    private var target = source
    private var ride: StreetRide? = null
    private var startedAt = now - SLIDE
    private var lastUpdateAt = now

    /** @param streets les rues de sa ligne, si la carte les montre ; sinon il glisse tout droit. */
    fun updateWith(newVehicle: Vehicle, streets: StreetRoutes?, now: Double) {
        val here = placeAt(now)
        val distance = fastDistance2D(here.position, newVehicle.coordinate)
        currentVehicle = newVehicle
        lastUpdateAt = now
        // Sous un mètre, c'est le bruit du GPS : il garde sa place, et le cap qu'on lui connaît
        if (distance < NOISE_METERS && (target.bearing != 0.0 || newVehicle.bearing == 0.0)) return
        val isJump = distance > JUMP_METERS
        target = StreetRide.Place(newVehicle.coordinate, newVehicle.bearing)
        source = if (isJump) target else here
        ride = if (isJump) null else streets?.ride(here.position, newVehicle.coordinate, newVehicle.bearing)
        startedAt = now
    }

    /** Où il est à cet instant, et vers où il est tourné (0 si on ne le sait pas). */
    fun placeAt(now: Double): StreetRide.Place {
        val elapsed = now - startedAt
        val place = ride?.at(elapsed) ?: slidingAt(elapsed)
        return StreetRide.Place(place.position, StreetRide.bearing(source.bearing, place.bearing, elapsed))
    }

    private fun slidingAt(elapsed: Double): StreetRide.Place {
        if (elapsed >= SLIDE) return target
        val t = easeOutQuad(elapsed / SLIDE)
        return StreetRide.Place(
            LatLng(
                source.position.latitude + (target.position.latitude - source.position.latitude) * t,
                source.position.longitude + (target.position.longitude - source.position.longitude) * t
            ),
            target.bearing
        )
    }

    /** Il est encore en route vers sa dernière position connue. */
    fun isMoving(now: Double): Boolean = now - startedAt < (ride?.duration ?: SLIDE)

    /** Sans nouvelle de lui depuis assez longtemps pour le retirer. */
    fun isStale(now: Double): Boolean = now - lastUpdateAt > GRACE

    private companion object {
        /** Temps d'un glissement tout droit, et temps où il reste sur la carte sans être annoncé, en secondes. */
        const val SLIDE = 5.0
        const val GRACE = 25.0

        const val NOISE_METERS = 1.0

        /** Au-delà, il y va d'un coup : c'est une erreur de GPS ou une autre course. */
        const val JUMP_METERS = 500.0
    }
}
