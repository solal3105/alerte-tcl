package com.alertetcl.shared

import com.alertetcl.shared.design.Film
import com.alertetcl.shared.models.VehicleModel
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Un film ou un dessin oublié sur une plateforme n'y laisserait qu'un vide : tous ont leurs fichiers sur les deux. */
class PicturesTest {
    @Test
    fun everyFilmIsOnBothPlatformsDayAndNight() {
        for (film in Film.entries) {
            assertThere("$IPHONE/Films/${film.key}.mov", "$IPHONE/Films/${film.key}-nuit.mov")
            assertThere("$ANDROID/raw/film_${film.key}.mp4", "$ANDROID/raw-night/film_${film.key}.mp4")
            // L'accueil part de l'icône, qui ne change pas la nuit
            assertDrawn("Films/${film.key}", "film_${film.key}", hasNight = film != Film.WELCOME)
        }
    }

    @Test
    fun everyVehicleIsDrawnOnBothPlatformsDayAndNight() {
        for (model in VehicleModel.entries) for (version in listOf("", "grand", "embete", "profil")) {
            val name = listOf(model.key, version).filter { it.isNotEmpty() }
            assertDrawn("Vehicules/${name.joinToString("-")}", "vehicule_${name.joinToString("_")}")
        }
    }

    private fun assertDrawn(iPhone: String, android: String, hasNight: Boolean = true) {
        val images = "$IPHONE/Assets.xcassets/$iPhone.imageset"
        assertThere("$images/clair.png", "$ANDROID/drawable-nodpi/$android.webp")
        if (hasNight) assertThere("$images/sombre.png", "$ANDROID/drawable-night-nodpi/$android.webp")
    }

    private fun assertThere(vararg files: String) = files.forEach { assertTrue(File("..", it).isFile, "$it manque") }

    private companion object {
        const val IPHONE = "AlerteTCL"
        const val ANDROID = "androidApp/src/main/res"
    }
}
