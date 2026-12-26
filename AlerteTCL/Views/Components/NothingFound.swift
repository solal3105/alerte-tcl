import Shared
import SwiftUI

/// Une recherche qui ne donne rien : la mascotte cherche encore, et le texte le dit (parité Android NothingFound).
struct NothingFound: View {
    let text: String

    var body: some View {
        VStack(spacing: 6) {
            FilmView(film: .searching)
            Text(text)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 24)
        .padding(.top, 12)
        .padding(.bottom, 24)
    }
}
