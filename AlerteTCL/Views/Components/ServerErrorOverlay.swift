import Shared
import SwiftUI

/// Carte posée au centre d'une carte de stationnement, des chantiers ou des Vélo'v quand Grand Lyon ne répond pas : ce qui
/// se passe, dit simplement (`DataOutage`, module partagé), et « Réessayer » (parité Android MapDataErrorCard).
struct ServerErrorOverlay: View {
    let error: String
    let onRetry: () -> Void
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        let outage = DataOutage.companion.of(error: error)
        VStack(spacing: 16) {
            // Très grande taille de texte : la mascotte laisse la place à ce qui se lit
            if !textSize.isAccessibilitySize {
                FilmView(film: outage.film)
            }

            Text(outage.title)
                .font(.headline)
                .multilineTextAlignment(.center)

            Text(outage.message)
                .font(.caption)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)

            Button(DataOutage.companion.RETRY, action: onRetry)
                .buttonStyle(.borderedProminent)
                .tint(Color.appAccent)
        }
        .frame(maxWidth: 320)
        .padding([.horizontal, .bottom], 24)
        .padding(.top, textSize.isAccessibilitySize ? 24 : 8)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 24))
        .shadow(color: .black.opacity(0.15), radius: 16, x: 0, y: 6)
        .padding(20)
    }
}
