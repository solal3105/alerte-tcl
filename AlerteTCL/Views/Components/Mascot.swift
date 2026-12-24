import Shared
import SwiftUI

/// La mascotte sur un écran qui n'a rien à montrer, et là seulement (DESIGN.md, « Mascotte »). Elle paraît dès qu'elle est
/// prête. Décorative : le texte dessous dit ce qui se passe (parité Android Mascot).
struct Mascot: View {
    @StateObject private var canvas: VehicleCanvasState<MascotVehicle>

    init(mood: MascotMood) {
        let isStill = UIAccessibility.isReduceMotionEnabled
        _canvas = StateObject(wrappedValue: VehicleCanvasState(model: .tram) {
            MascotVehicle(model: $0, mood: mood, isStill: isStill)
        })
    }

    var body: some View {
        PlacedVehicle(canvas: canvas, place: .emptyScreen, onDrag: nil) { EmptyView() }
            .opacity(canvas.isShown ? 1 : 0)
            .animation(.easeOut(duration: 0.3), value: canvas.isShown)
    }
}

/// Une recherche qui ne donne rien : la mascotte cherche encore, et le texte le dit.
struct NothingFound: View {
    let text: String

    var body: some View {
        VStack(spacing: 14) {
            Mascot(mood: .searching)
            Text(text)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 24)
        .padding(.top, 28)
        .padding(.bottom, 24)
    }
}
