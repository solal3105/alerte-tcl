package com.alertetcl.shared

import com.alertetcl.shared.models.CityTile
import kotlin.test.Test
import kotlin.test.assertEquals

class CityTileTest {
    @Test
    fun theFilmsPlayOneAfterTheOtherThenStartAgain() {
        val turn = generateSequence(CityTile.all.first()) { it.next }.take(CityTile.all.size + 1).toList()
        assertEquals(CityTile.all + CityTile.all.first(), turn)
        assertEquals(CityTile.all.size, CityTile.all.map { it.film }.distinct().size)
    }
}
