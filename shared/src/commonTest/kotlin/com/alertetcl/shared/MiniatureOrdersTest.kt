package com.alertetcl.shared

import com.alertetcl.shared.design.MiniatureOrders
import com.alertetcl.shared.design.MiniaturePicture
import com.alertetcl.shared.models.VehicleModel
import com.alertetcl.shared.vehicle3d.StageLight
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MiniatureOrdersTest {
    private fun picture(direction: Int) = MiniaturePicture(VehicleModel.BUS, StageLight.DAY, pixels = 300, direction = direction, elevation = 45)

    @Test
    fun theMostAwaitedIsPaintedFirst() {
        val orders = MiniatureOrders()
        orders.ask(picture(10), gap = 4.0)
        orders.ask(picture(20), gap = null)
        orders.ask(picture(30), gap = 25.0)
        orders.ask(picture(10), gap = 2.0)
        assertEquals(picture(20), orders.next(), "ce véhicule n'a encore aucune image")
        assertEquals(picture(30), orders.next())
        assertNull(orders.next(), "le peintre a de quoi faire")
        orders.finish(picture(20), isPainted = true)
        assertEquals(picture(10), orders.next())
    }

    @Test
    fun whatTheMapNoLongerAsksForIsForgotten() {
        val orders = MiniatureOrders()
        orders.ask(picture(10), gap = null)
        orders.renew()
        orders.ask(picture(15), gap = 3.0)
        assertEquals(picture(15), orders.next())
        assertNull(orders.next())
    }

    @Test
    fun aPictureIsNotPaintedTwice() {
        val orders = MiniatureOrders()
        orders.ask(picture(10), gap = null)
        assertEquals(picture(10), orders.next())
        orders.renew()
        orders.ask(picture(10), gap = null)
        assertNull(orders.next(), "elle est déjà en route")
        orders.finish(picture(10), isPainted = false)
        orders.ask(picture(10), gap = null)
        assertNull(orders.next(), "le téléphone n'y arrive pas")
    }
}
