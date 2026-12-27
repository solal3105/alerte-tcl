package com.alertetcl.shared.models

/** Pourquoi le bouton « Ma position » d'une carte ne peut pas y répondre, et ce que l'application en dit avant de mener aux réglages. */
enum class LocationRefusal(val body: String) {
    /** On l'a refusée à l'application, et le téléphone ne repose plus la question. */
    APP(
        "Autorisez Lyon Pocket à utiliser votre position dans les réglages de votre téléphone. Elle n'est ni enregistrée, ni envoyée " +
            "à Lyon Pocket."
    ),

    /** La localisation de tout le téléphone est coupée. */
    PHONE("La localisation de votre téléphone est coupée. Vous pouvez la rallumer dans ses réglages.");

    companion object {
        const val TITLE = "La carte ne sait pas où vous êtes"
        const val SETTINGS = "Ouvrir les réglages"
        const val LATER = "Plus tard"
    }
}
