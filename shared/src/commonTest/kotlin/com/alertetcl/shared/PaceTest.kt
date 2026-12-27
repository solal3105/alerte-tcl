package com.alertetcl.shared

import com.alertetcl.shared.vehicle3d.Pace
import com.alertetcl.shared.vehicle3d.Pace.Advice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PaceTest {
    /** Ce que conseille la mesure, avec le rang de l'image : [paint] dit en combien de secondes se peint la suivante, selon les allègements reçus. */
    private fun advices(images: Int, paint: (image: Int, reductions: Int) -> Double): List<Pair<Int, Advice>> {
        val pace = Pace()
        val given = mutableListOf<Pair<Int, Advice>>()
        for (image in 1..images) {
            val advice = pace.after(paint(image, given.size))
            if (advice != Advice.KEEP) given += image to advice
            if (advice == Advice.STOP) break
        }
        return given
    }

    @Test
    fun aPhoneThatKeepsUpIsLeftAlone() {
        assertEquals(emptyList(), advices(600) { _, _ -> 1.0 / 60 })
    }

    @Test
    fun aSlowPhonePaintsLessPointsTwiceAtMost() {
        // Trente images par seconde, quoi qu'on fasse : la 3D reste, un peu plus douce
        val given = advices(600) { _, _ -> 1.0 / 30 }
        assertEquals(listOf(Advice.LIGHTEN, Advice.LIGHTEN), given.map { it.second })
        assertTrue(given.first().first <= 60, "Il attend ${given.first().first} images avant de s'alléger")
    }

    @Test
    fun lighteningOnceIsEnoughWhenThePhoneThenKeepsUp() {
        assertEquals(listOf(Advice.LIGHTEN), advices(600) { _, reductions -> 0.04 / (1 shl reductions) }.map { it.second })
    }

    @Test
    fun aPhoneWithoutAGraphicsCardStopsAtTheThirdImage() {
        // Une image y prend de quelques dixièmes de seconde à plus d'une seconde
        assertEquals(listOf(3 to Advice.STOP), advices(600) { image, _ -> if (image == 1) 1.7 else 0.4 })
    }

    @Test
    fun aHopelessPhoneStopsWithinSeconds() {
        // Juste assez vite pour que chaque image compte entière
        var spent = 0.0
        val given = advices(600) { _, _ -> 0.24.also { spent += it } }
        assertEquals(listOf(Advice.STOP), given.map { it.second })
        assertTrue(spent <= 3.0, "La 3D a fait attendre $spent secondes")
    }

    @Test
    fun aPhoneStillTooSlowOnceLightenedStops() {
        // L'alléger devait suffire, et ne change rien
        assertEquals(listOf(Advice.LIGHTEN, Advice.LIGHTEN, Advice.STOP), advices(600) { _, _ -> 0.09 }.map { it.second })
    }

    @Test
    fun theFirstImagesAndAPauseDoNotCount() {
        // Le programme se prépare aux deux premières, et l'application quitte l'écran pendant la centième
        val paint = { image: Int, _: Int -> if (image <= 2) 0.4 else if (image == 100) 40.0 else 0.008 }
        assertEquals(emptyList(), advices(600, paint))
    }
}
