package com.alertetcl.shared

import com.alertetcl.shared.vehicle3d.IconBackdrop
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class IconBackdropTest {
    /** Du plus petit téléphone à la tablette, en portrait et en paysage. */
    private val screens = listOf(320.0 to 568.0, 430.0 to 932.0, 360.0 to 800.0, 1024.0 to 1366.0, 1366.0 to 1024.0)

    @Test
    fun itOpensFromTheIconToTheWholeScreen() {
        for ((width, height) in screens) {
            val icon = IconBackdrop(width, height)
            val closed = icon.disc(opening = 0.0, tipY = 0.5 * height)
            assertEquals(icon.centerX, closed.x, 1e-9)
            assertEquals(icon.centerY, closed.y, 1e-9)
            assertTrue(closed.ringRadius < icon.size / 2, "l'icône tient dans son carré")

            val open = icon.disc(opening = 1.0, tipY = 0.5 * height)
            assertEquals(0.52 * width, open.tipX, 1e-9)
            assertEquals(0.5 * height, open.tipY, 1e-9)
            for (x in listOf(0.0, width)) for (y in listOf(0.0, height)) {
                assertTrue(hypot(x - open.x, y - open.y) < open.radius, "le disque remplit l'écran de $width sur $height")
            }
        }
    }

    @Test
    fun theBlueSectorEndsOnTheEdgeOfTheRing() {
        for ((width, height) in screens) for (opening in listOf(0.0, 0.3, 1.0)) {
            val disc = IconBackdrop(width, height).disc(opening, tipY = 0.4 * height)
            // Vus de la pointe, les deux bouts de l'arc sont dans les directions mesurées sur l'icône
            for ((angle, rise) in listOf(disc.sectorStart to 67.9, disc.sectorStart + disc.sectorSweep to 20.9)) {
                val dx = disc.x + disc.ringRadius * cos(angle * PI / 180) - disc.tipX
                val dy = disc.y + disc.ringRadius * sin(angle * PI / 180) - disc.tipY
                assertEquals(rise, atan2(-dy, dx) * 180 / PI, 1e-6)
            }
            assertTrue(disc.sectorSweep in 0.0..90.0)
        }
    }

    @Test
    fun itGrowsWithoutGoingBack() {
        for ((width, height) in screens) {
            val radii = (0..20).map { IconBackdrop(width, height).disc(it / 20.0, tipY = 0.5 * height).radius }
            assertEquals(radii.sorted(), radii)
        }
    }
}
