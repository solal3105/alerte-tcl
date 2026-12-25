package com.alertetcl.shared.models

import com.alertetcl.shared.design.AboutImage
import com.alertetcl.shared.design.NetworkPoster
import io.ktor.http.encodeURLParameter

/** Le téléphone qui affiche la page : quelques réponses et quelques crédits ne sont pas les mêmes. */
enum class Phone { IPHONE, ANDROID }

/** Un morceau de phrase, touchable s'il a une [address]. */
data class TextPiece(val text: String, val address: String? = null)

/** Où suivre Solal. */
enum class SocialNetwork(val title: String, val icon: AboutImage, val address: String) {
    LINKEDIN("LinkedIn", AboutImage.LINKEDIN, "https://www.linkedin.com/in/solal-gendrin/"),
    INSTAGRAM("Instagram", AboutImage.INSTAGRAM, "https://www.instagram.com/solal_gendrin/"),
    BLUESKY("Bluesky", AboutImage.BLUESKY, "https://bsky.app/profile/solalgendrin.bsky.social"),
    X("X", AboutImage.X, "https://x.com/_solal_")
}

/** Une question fréquente et sa réponse, qui s'ouvre dessous. */
enum class AboutQuestion(val title: String, private val onIphone: String, private val onAndroid: String? = onIphone) {
    BUS_POSITION(
        "Pourquoi le bus n'est-il pas au bon endroit sur la carte\u00A0?",
        "Sa position est publiée avec au moins 45\u00A0secondes de retard. Sur la route, il est donc déjà un peu plus loin. " +
            "Quand un véhicule n'a pas donné de position depuis une minute et demie, la carte le retire."
    ),
    METRO(
        "Pourquoi ne voit-on pas les métros rouler\u00A0?",
        "Les positions du métro et du funiculaire ne sont pas publiées. Vous avez quand même leurs stations, leurs horaires " +
            "et leurs perturbations."
    ),
    LATE_NOTIFICATIONS(
        "Pourquoi les notifications arrivent-elles parfois en retard\u00A0?",
        onIphone = "C'est votre iPhone qui vérifie vos lignes, au mieux toutes les quinze minutes. Si vous fermez " +
            "l'application en la balayant vers le haut, il arrête de vérifier jusqu'à la prochaine ouverture.",
        onAndroid = "C'est votre téléphone qui vérifie vos lignes, environ toutes les trente minutes. Il le fait moins " +
            "souvent quand il économise sa batterie."
    ),
    WIDGETS(
        "Comment ajouter un widget\u00A0?",
        onIphone = "Restez appuyé sur le fond de votre écran d'accueil, touchez «\u00A0Modifier\u00A0», puis " +
            "«\u00A0Ajouter un widget\u00A0», et cherchez Lyon\u00A0Pocket.",
        onAndroid = null
    ),
    LOCATION(
        "Que faites-vous de ma position\u00A0?",
        "Elle sert à centrer la carte et à trouver ce qui est près de vous. Je ne l'enregistre pas, et vous pouvez la " +
            "refuser\u00A0: l'application marche aussi sans elle. Vos lignes et vos réglages restent sur votre téléphone."
    ),
    ORIGIN(
        "Pourquoi avez-vous créé cette application\u00A0?",
        "Fin 2025, l'application TCL\u00A0Live s'est arrêtée, mais les positions des bus et des trams sont restées publiques. " +
            "Un soir, je me suis lancé le défi de la recréer, juste pour le fun, en améliorant ce qui me frustrait dans " +
            "l'ancienne. Vous êtes maintenant des milliers à l'utiliser\u00A0: merci de votre confiance."
    );

    /** Nulle si la question ne se pose pas sur ce téléphone. */
    fun answer(phone: Phone): String? = if (phone == Phone.IPHONE) onIphone else onAndroid
}

/** Un autre projet de Solal, montré par une affiche dont [pitch] est le titre, ligne par ligne. */
enum class OtherProject(val title: String, val pitch: String, private val onIphone: String, private val onAndroid: String = onIphone) {
    PROCHAINE_LIGNE("Prochaine ligne", "${NetworkPoster.TITLE} ${NetworkPoster.LAST_YEAR}", "https://tcl-2040.com/"),
    OPEN_PROJETS("Open Projets", "Suivez les projets\net les chantiers\nde votre commune", "https://openprojets.com/home"),
    NADIR(
        "Nadir", "Sachez quand ouvrir\net quand fermer\nvos fenêtres",
        onIphone = "https://apps.apple.com/fr/app/nadir/id6788036137", onAndroid = "https://solal3105.github.io/NADIR2/"
    );

    fun address(phone: Phone): String = if (phone == Phone.IPHONE) onIphone else onAndroid

    /** L'affiche, lue à voix haute. */
    val spoken: String get() = "$title. ${pitch.replace('\n', ' ')}"
}

/** La page « À propos » des deux applications : ce qui s'y écrit et ce qu'on y ouvre. */
object About {
    const val NAME = "Lyon Pocket"
    const val PROMISE = "L'application est gratuite, sans\u00A0publicité, sans\u00A0compte et sans\u00A0traçage."

    const val AUTHOR = "Solal Gendrin"
    val authorTexts = listOf(
        "Je siège à la Métropole de Lyon pour Villeurbanne, chez les écologistes.",
        "Le soir, je code des outils pour rendre la ville plus lisible."
    )
    const val PORTRAIT = "Portrait de Solal Gendrin"

    const val QUESTIONS = "Questions fréquentes"
    const val WIDGET_GALLERY = "Découvrir la galerie des widgets"
    const val PROJECTS = "Mes autres projets"
    const val OPEN_PROJECT = "Ouvrir"

    fun questions(phone: Phone): List<AboutQuestion> = AboutQuestion.entries.filter { it.answer(phone) != null }

    const val WRITE = "Écrivez-moi"

    /** L'adresse de contact de la page d'aide de l'application. */
    const val MAIL = "solal.gendrin@gmail.com"
    const val NO_MAIL_APP = "Aucune messagerie n'est installée sur ce téléphone. Vous pouvez m'écrire à cette adresse\u00A0:"
    const val COPY_MAIL = "Copier l'adresse"

    /** Ouvre dans la messagerie un message déjà commencé, qui dit la [version] de l'application et le téléphone, [device]. */
    fun mailLink(version: String, device: String): String {
        val body = "Bonjour,\r\n\r\n\r\n\r\n$NAME $version, $device"
        return "mailto:$MAIL?subject=${NAME.encodeURLParameter()}&body=${body.encodeURLParameter()}"
    }

    const val THANKS = "Un immense merci à la Métropole de Lyon et au Sytral d'avoir ouvert leurs données. Sans elles, rien de " +
        "tout ça n'existerait."

    /**
     * D'où vient ce que l'application affiche, et sa [version], paragraphe par paragraphe. Les cartes d'Android ne montrent pas
     * elles-mêmes les crédits d'OpenStreetMap, que sa licence exige : c'est ici qu'ils sont.
     *
     * @param showsPortrait la photo de Solal est affichée : elle est créditée.
     */
    fun credits(phone: Phone, version: String, showsPortrait: Boolean): List<List<TextPiece>> {
        val data = listOf(TextPiece("Les données viennent de "), TextPiece("data.grandlyon.com", "https://data.grandlyon.com"), TextPiece(" et de SYTRAL Mobilités"))
        val map = when (phone) {
            Phone.IPHONE -> listOf(TextPiece(", et la carte de Plans d'Apple."))
            Phone.ANDROID -> listOf(
                TextPiece(". Le plan vient d'"), TextPiece("OpenStreetMap", "https://www.openstreetmap.org/copyright"),
                TextPiece(" (©\u00A0ses contributeurs, licence ODbL), dessiné par "), TextPiece("OpenFreeMap", "https://openfreemap.org"),
                TextPiece(" (©\u00A0OpenMapTiles), et la vue satellite d'Esri, Maxar et Earthstar Geographics.")
            )
        }
        val portrait = if (showsPortrait) "Mon portrait est de Marie Allenou, pour Rue89Lyon. " else ""
        return listOf(
            data + map,
            listOf(TextPiece("${portrait}Les cartes de mes projets viennent d'OpenStreetMap et de Mapbox.")),
            listOf(TextPiece("Lyon Pocket est une application indépendante, sans lien avec SYTRAL Mobilités, Keolis Lyon ou TCL.")),
            listOf(
                TextPiece("Politique de confidentialité", "https://lyon-pocket.netlify.app/privacy"),
                TextPiece("\nVersion $version, faite à Villeurbanne")
            )
        )
    }
}
