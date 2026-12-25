package com.alertetcl.shared

import com.alertetcl.shared.models.About
import com.alertetcl.shared.models.AboutQuestion
import com.alertetcl.shared.models.OtherProject
import com.alertetcl.shared.models.Phone
import com.alertetcl.shared.models.SocialNetwork
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AboutTest {
    private fun credits(phone: Phone, showsPortrait: Boolean = true) = About.credits(phone, "2.3", showsPortrait).flatten()

    @Test
    fun everyPhoneHasItsAnswers() {
        assertEquals(AboutQuestion.entries, About.questions(Phone.IPHONE))
        assertEquals(AboutQuestion.entries - AboutQuestion.WIDGETS, About.questions(Phone.ANDROID), "il n'y a pas de widget sur Android")
        assertTrue("quinze minutes" in AboutQuestion.LATE_NOTIFICATIONS.answer(Phone.IPHONE).orEmpty())
        assertTrue("trente minutes" in AboutQuestion.LATE_NOTIFICATIONS.answer(Phone.ANDROID).orEmpty())
        assertFalse(About.questions(Phone.ANDROID).any { "iPhone" in it.answer(Phone.ANDROID).orEmpty() })
    }

    @Test
    fun theTextsNeverLeaveAPunctuationMarkAlone() {
        val texts = Phone.entries.flatMap { phone -> About.questions(phone).flatMap { listOf(it.title, it.answer(phone).orEmpty()) } + credits(phone).map { it.text } } +
            About.PROMISE + About.authorTexts + About.THANKS + OtherProject.entries.map { it.pitch }
        for (text in texts) assertFalse(Regex(" [?:;!»]|« ").containsMatchIn(text), "une espace insécable manque : $text")
    }

    @Test
    fun theMapsAreCreditedAsTheirLicenceAsks() {
        val android = credits(Phone.ANDROID)
        for (credit in listOf("OpenStreetMap", "©\u00A0ses contributeurs, licence ODbL", "OpenFreeMap", "OpenMapTiles", "Esri, Maxar et Earthstar Geographics")) {
            assertTrue(android.any { credit in it.text }, "$credit doit rester cité")
        }
        assertTrue(android.any { it.address == "https://www.openstreetmap.org/copyright" })
        assertTrue(credits(Phone.IPHONE).any { "Plans d'Apple" in it.text })
    }

    @Test
    fun thePortraitIsCreditedOnlyWhenItIsShown() {
        for (phone in Phone.entries) {
            assertTrue(credits(phone).any { "Marie Allenou, pour Rue89Lyon" in it.text })
            assertFalse(credits(phone, showsPortrait = false).any { "portrait" in it.text })
        }
    }

    @Test
    fun theMessageSaysWhichVersionRunsOnWhichPhone() {
        val link = About.mailLink("2.3", "iPhone, iOS 26.1")
        assertTrue(link.startsWith("mailto:${About.MAIL}?subject=Lyon%20Pocket&body=Bonjour%2C%0D%0A"), link)
        assertTrue(link.endsWith("Lyon%20Pocket%202.3%2C%20iPhone%2C%20iOS%2026.1"), link)
    }

    @Test
    fun everyLinkIsSecure() {
        val links = SocialNetwork.entries.map { it.address } + Phone.entries.flatMap { phone -> OtherProject.entries.map { it.address(phone) } + credits(phone).mapNotNull { it.address } }
        assertTrue(links.all { it.startsWith("https://") }, "$links")
    }

    @Test
    fun aPosterIsReadInOneSentence() {
        assertEquals("Prochaine ligne. Construisez le réseau TCL de 2038", OtherProject.PROCHAINE_LIGNE.spoken)
        assertEquals("Nadir. Sachez quand ouvrir et quand fermer vos fenêtres", OtherProject.NADIR.spoken)
    }
}
