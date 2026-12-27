import SwiftUI

/// Posé au centre d'une carte tant que ses données ne sont pas arrivées. Il ne paraît qu'au bout d'une seconde : d'ordinaire, elles
/// sont là avant.
struct MapLoadingOverlay: View {
    let text: String
    @State private var isLate = false

    var body: some View {
        VStack(spacing: 16) {
            ProgressView()
                .scaleEffect(1.5)
            Text(text)
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .padding(24)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 24))
        .shadow(color: .black.opacity(0.12), radius: 12, x: 0, y: 4)
        .opacity(isLate ? 1 : 0)
        .animation(.easeOut(duration: 0.2), value: isLate)
        .task {
            try? await Task.sleep(for: .seconds(1))
            isLate = true
        }
    }
}
