package com.alertetcl.shared

import com.alertetcl.shared.design.MiniatureCamera
import com.alertetcl.shared.design.MiniatureOrders
import com.alertetcl.shared.design.MiniaturePicture
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.StageLight
import kotlin.math.PI
import kotlin.math.tan
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MiniatureOrdersTest {
    private val painted = mutableSetOf<MiniaturePicture>()
    private val orders = MiniatureOrders(turns = true) { it in painted }

    private fun picture(direction: Int, model: VehicleModel = VehicleModel.BUS) = MiniaturePicture(model, StageLight.DAY, pixels = 300, direction = direction, elevation = 45)

    /** Ce que montre un véhicule vu dans cette direction, sur une carte à plat. */
    private fun show(direction: Int, shown: MiniaturePicture? = null, model: VehicleModel = VehicleModel.BUS) =
        orders.choose(MiniatureCamera(heading = 0.0, pitch = 0.0, shrink = 0.0).view(direction.toDouble(), 0.0, 0.0), picture(direction, model), shown)

    private fun paintNext(): MiniaturePicture? = orders.next()?.also {
        painted += it
        orders.finish(it, isPainted = true)
    }

    @Test
    fun theMostAwaitedIsPaintedFirst() {
        assertEquals(picture(10), show(10, shown = picture(10)), "il a déjà la bonne")
        assertEquals(picture(17), show(20, shown = picture(17)), "il garde la sienne en attendant")
        assertNull(show(100), "il n'a encore rien à montrer")
        assertEquals(picture(209), show(214, shown = picture(209)))
        assertEquals(picture(100), orders.next())
        assertEquals(picture(214), orders.next())
        assertNull(orders.next(), "le peintre a de quoi faire")
        orders.finish(picture(100), isPainted = true)
        assertEquals(picture(20), orders.next())
    }

    @Test
    fun whatTheMapNoLongerAsksForIsForgotten() {
        show(10)
        orders.renew()
        show(15)
        assertEquals(picture(15), paintNext())
        assertNotEquals(picture(10), paintNext())
    }

    @Test
    fun aPictureIsNotPaintedTwice() {
        show(10)
        assertEquals(picture(10), orders.next())
        orders.renew()
        show(10)
        assertNotEquals(picture(10), orders.next(), "elle est déjà en route")
        orders.finish(picture(10), isPainted = false)
        show(10)
        assertNotEquals(picture(10), orders.next(), "le téléphone n'y arrive pas")
    }

    @Test
    fun theTourOfEachModelIsPaintedOnceNothingElseIsAwaited() {
        show(10)
        show(20)
        val first = List(2) { paintNext() }
        assertEquals(setOf(picture(10), picture(20)), first.toSet())
        val ahead = generateSequence { paintNext() }.toList()
        assertEquals((0 until 360 step 15).toList(), ahead.map { it.direction })
        assertTrue(ahead.all { it.isRough && it.pixels < 300 }, "des ébauches")
        show(40)
        assertEquals(listOf(picture(40)), generateSequence { paintNext() }.toList(), "le tour n'est fait qu'une fois")
        show(40, model = VehicleModel.TRAM)
        assertEquals(1 + ahead.size, generateSequence { paintNext() }.count(), "un autre modèle a le sien")
    }

    @Test
    fun aMapThatDoesNotTurnNeedsNoTour() {
        val orders = MiniatureOrders(turns = false) { it in painted }
        orders.choose(MiniatureCamera(heading = 0.0, pitch = 0.0, shrink = 0.0).view(10.0, 0.0, 0.0), picture(10), shown = null)
        assertEquals(picture(10), orders.next())
        assertNull(orders.next())
    }

    @Test
    fun aRoughPictureWaitsForTheRightOne() {
        show(0)
        while (paintNext() != null) Unit
        val rough = show(100, shown = picture(0))
        assertEquals(105, rough?.direction)
        assertEquals(rough, show(100), "un véhicule qui arrive n'attend pas non plus")
        assertEquals(picture(100), paintNext())
        assertEquals(picture(100), show(100, shown = rough))
    }

    @Test
    fun aSharpPictureIsKeptAsLongAsItIsCloseEnough() {
        show(0)
        while (paintNext() != null) Unit
        assertEquals(picture(0), show(8, shown = picture(0)), "à peine tourné, il reste net")
        val rough = show(15, shown = picture(0))
        assertEquals(15, rough?.direction)
        assertEquals(rough, show(24, shown = rough), "entre deux ébauches, il n'hésite pas")
        assertEquals(30, show(25, shown = rough)?.direction)
    }

    @Test
    fun whileTheMapTurnsTheRoughOneIsPaintedFirst() {
        assertEquals(picture(0), show(100, shown = picture(0)))
        assertEquals(105, paintNext()?.direction)
        assertEquals(picture(100), paintNext())
    }

    @Test
    fun howeverFastTheMapTurnsNoVehicleIsFarFromItsPicture() {
        val random = Random(1)
        val models = List(20) { listOf(VehicleModel.BUS, VehicleModel.TRAM, VehicleModel.METRO).random(random) }
        val bearings = models.map { random.nextDouble(360.0) }
        val places = models.map { random.nextDouble(-200.0, 200.0) to random.nextDouble(-400.0, 400.0) }
        val shown = arrayOfNulls<MiniaturePicture>(models.size)
        var worst = 0.0
        fun pass(heading: Double) {
            val camera = MiniatureCamera(heading, pitch = 55.0, shrink = tan(55 * PI / 180) / 1400)
            orders.renew()
            for (i in models.indices) {
                val view = camera.view(bearings[i], places[i].first, places[i].second)
                shown[i] = orders.choose(view, view.picture(models[i], StageLight.DAY, side = 91.0, density = 3.0, shown = shown[i]), shown[i])
                shown[i]?.let { worst = maxOf(worst, view.gap(it)) }
            }
        }
        pass(heading = 0.0)
        while (paintNext() != null) Unit
        // Un tour en deux secondes, pour un peintre qui n'a le temps que de vingt images
        for (frame in 0..120) {
            pass(heading = 3.0 * frame)
            if (frame % 6 == 0) paintNext()
        }
        assertTrue(worst < 21, "$worst")
    }
}
