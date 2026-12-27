import SwiftUI

/// Une image et, à côté, ce qui se lit. Avec un très grand texte, l'image passe au-dessus et lui laisse toute la
/// largeur (parité Android PictureAndText).
struct PictureAndText<Picture: View, Words: View>: View {
    /// L'image est à droite du texte.
    var isPictureLast = false
    @ViewBuilder let picture: Picture
    @ViewBuilder let text: Words
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        if textSize.isAccessibilitySize {
            VStack(alignment: .leading, spacing: 14) {
                picture
                text
            }
        } else {
            HStack(spacing: 14) {
                if !isPictureLast { picture }
                text.frame(maxWidth: .infinity, alignment: .leading)
                if isPictureLast { picture }
            }
        }
    }
}
