import Shared
import SwiftUI

/// Le haut de la page « À propos », large de `width` et jusque sous la barre d'état : le tram de l'icône de l'application, en
/// grand, sur le vert et le bleu de l'icône, puis le nom de l'application et sa promesse. Parité Android AboutOpeningView.
struct AboutOpeningView: View {
    let width: CGFloat
    let statusBar: CGFloat
    /// Faux quand la page a défilé plus bas.
    let isVisible: Bool

    var body: some View {
        let opening = AboutOpening(width: width)
        let isNarrow = width.isNarrow
        VStack(spacing: 0) {
            Color.clear
                .frame(height: CGFloat(opening.height))
                .overlay(alignment: .topLeading) {
                    FilmView(film: .about, width: CGFloat(opening.filmWidth), isPlaying: isVisible)
                        .offset(x: CGFloat(opening.filmLeft), y: CGFloat(opening.filmTop))
                }
            VStack(spacing: 3) {
                Text(About.shared.NAME)
                    .tracking(-1)
                    .aboutText(isNarrow ? 41 : 46, lineHeight: isNarrow ? 47 : 52, weight: .bold, design: .rounded)
                    .accessibilityAddTraits(.isHeader)
                BalancedLines {
                    Text(About.shared.PROMISE)
                        .aboutText(isNarrow ? 17 : 18, lineHeight: isNarrow ? 24 : 25)
                }
            }
            .multilineTextAlignment(.center)
            .foregroundStyle(Color(token: AppColors.shared.onOpening))
            .padding(.horizontal, 20)
            .mask(alignment: .top) { belowStatusBar }
        }
        .frame(maxWidth: .infinity)
        .padding(.top, statusBar)
        .padding(.bottom, 30)
        .background { backdrop(opening).padding(.top, -Self.overscroll) }
    }

    /// Efface les mots qui passent sous l'heure et la batterie, quand la page défile.
    private var belowStatusBar: some View {
        let bottom = statusBar
        let fade = bottom / 3
        return VStack(spacing: 0) {
            LinearGradient(colors: [.clear, .black], startPoint: .top, endPoint: .bottom).frame(height: fade)
            Color.black
        }
        .padding(.top, -fade)
        .visualEffect { mask, place in mask.offset(y: max(0, bottom - place.frame(in: .scrollView).minY)) }
    }

    /// Le vert et le bleu de l'icône. Ils continuent au-dessus de la page, que l'on découvre quand on la tire vers le bas.
    private func backdrop(_ opening: AboutOpening) -> some View {
        let greens = AppColors.shared.openingGreen.map { Color(token: $0) }
        return VStack(spacing: 0) {
            greens.first.frame(height: Self.overscroll)
            LinearGradient(colors: greens, startPoint: .top, endPoint: .bottom)
        }
        .overlay {
            Path(opening.sector)
                .fill(Color(token: AppColors.shared.openingBlue))
                .offset(y: Self.overscroll + statusBar)
        }
        .clipShape(.rect(bottomLeadingRadius: 36, bottomTrailingRadius: 36, style: .continuous))
    }

    private static let overscroll: CGFloat = 800
}
