import Shared
import SwiftUI
import UIKit

/// Onglet Info, la page « À propos » : le tram de l'icône et la promesse de l'application, qui l'a faite, les questions
/// fréquentes et de quoi écrire, les autres projets en affiches, puis les remerciements et les crédits. Tout ce qui s'écrit
/// vient du module partagé (`About`). Parité Android AboutScreen.
struct AboutView: View {
    /// Ouvre la galerie des widgets (réponse à une question, lien depuis un widget non réglé).
    @Binding var showWidgets: Bool
    @State private var isOpeningVisible = true

    var body: some View {
        NavigationStack {
            GeometryReader { page in
                let width = page.size.width
                ScrollView {
                    VStack(spacing: 0) {
                        AboutOpeningView(width: width, statusBar: page.safeAreaInsets.top, isVisible: isOpeningVisible)
                            .onGeometryChange(for: Bool.self) { $0.frame(in: .scrollView).maxY > 0 } action: { isOpeningVisible = $0 }
                        VStack(alignment: .leading, spacing: 40) {
                            AuthorCard(isNarrow: width.isNarrow)
                            VStack(alignment: .leading, spacing: 14) {
                                title(About.shared.QUESTIONS, isNarrow: width.isNarrow)
                                QuestionList(showWidgets: $showWidgets)
                                WriteButton()
                            }
                            VStack(alignment: .leading, spacing: 14) {
                                title(About.shared.PROJECTS, isNarrow: width.isNarrow)
                                ProjectPosters()
                            }
                            Credits()
                        }
                        .frame(maxWidth: 560)
                        .padding(.horizontal, width.isNarrow ? 16 : 20)
                        .padding(.top, 18)
                        .padding(.bottom, 40)
                    }
                    // Plus grands, des mots ne tiennent plus dans la largeur d'un téléphone et se coupent
                    .dynamicTypeSize(...DynamicTypeSize.accessibility3)
                }
                .ignoresSafeArea(edges: .top)
            }
            .overlay(alignment: .top) { statusBarVeil }
            .background(Color(.systemGroupedBackground))
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(isPresented: $showWidgets) { WidgetGalleryView() }
        }
    }

    private func title(_ text: String, isNarrow: Bool) -> some View {
        Text(text)
            .aboutText(isNarrow ? 26 : 28, lineHeight: isNarrow ? 32 : 34, weight: .bold, design: .rounded)
            .accessibilityAddTraits(.isHeader)
    }

    /// Garde l'heure et la batterie lisibles quand la page défile dessous.
    private var statusBarVeil: some View {
        let background = Color(.systemGroupedBackground)
        return Color.clear
            .frame(height: 12)
            .background(
                LinearGradient(stops: [.init(color: background, location: 0.6), .init(color: background.opacity(0), location: 1)], startPoint: .top, endPoint: .bottom),
                ignoresSafeAreaEdges: .top
            )
            .opacity(isOpeningVisible ? 0 : 1)
            .animation(.easeOut(duration: 0.2), value: isOpeningVisible)
            .allowsHitTesting(false)
    }
}

// MARK: - Qui l'a faite

/// Solal, à côté de sa photo. Quand les textes sont très grands, seul son nom tient à côté : ses phrases passent dessous. La
/// photo n'est pas dans le dépôt (`AboutImage.PORTRAIT`) : l'application en a une, ou s'en passe.
private struct AuthorCard: View {
    let isNarrow: Bool
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        let besidePortrait: CGFloat = isNarrow ? 14 : 18
        VStack(alignment: .leading, spacing: 7) {
            if !AboutImage.portrait.isInApp {
                name
                presentation
            } else if textSize > .xxLarge {
                HStack(spacing: besidePortrait) {
                    portrait.frame(height: 160)
                    name
                }
                presentation.padding([.horizontal, .bottom], 6)
            } else {
                HStack(spacing: besidePortrait) {
                    portrait.frame(minHeight: 200)
                    VStack(alignment: .leading, spacing: 7) {
                        name
                        presentation
                    }
                    .padding([.vertical, .trailing], 4)
                }
                .fixedSize(horizontal: false, vertical: true)
            }
        }
        .padding(AboutImage.portrait.isInApp ? 12 : 20)
        .aboutCard(radius: isNarrow ? 32 : 36)
    }

    private var portrait: some View {
        Color.clear
            .frame(width: isNarrow ? 104 : 118)
            .overlay(alignment: .top) { AboutPicture(image: .portrait).scaledToFill() }
            .clipShape(.rect(cornerRadius: isNarrow ? 22 : 25, style: .continuous))
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(About.shared.PORTRAIT)
            .accessibilityAddTraits(.isImage)
    }

    private var name: some View {
        Text(About.shared.AUTHOR)
            .aboutText(isNarrow ? 23 : 26, lineHeight: isNarrow ? 28 : 32, weight: .bold, design: .rounded)
            .accessibilityAddTraits(.isHeader)
    }

    private var presentation: some View {
        VStack(alignment: .leading, spacing: 7) {
            ForEach(About.shared.authorTexts, id: \.self) { text in
                BalancedLines { Text(text).aboutText(16, lineHeight: 22) }
            }
            HStack(spacing: isNarrow ? 5 : 8) {
                ForEach(SocialNetwork.entries, id: \.self) { NetworkButton(network: $0) }
            }
            .padding(.top, 6)
        }
    }
}

private struct NetworkButton: View {
    let network: SocialNetwork

    var body: some View {
        Link(destination: .trusted(network.address)) {
            Color.appAccent.opacity(0.12)
                .aspectRatio(1, contentMode: .fit)
                .overlay {
                    AboutPicture(image: network.icon, isSign: true)
                        .frame(width: 20, height: 20)
                        .foregroundStyle(Color.appAccent)
                }
                .clipShape(.circle)
        }
        .frame(maxWidth: 44)
        .accessibilityLabel(network.title)
    }
}

// MARK: - Les questions, et de quoi écrire

private struct QuestionList: View {
    @Binding var showWidgets: Bool

    var body: some View {
        let questions = About.shared.questions(phone: .iphone)
        VStack(spacing: 0) {
            ForEach(questions, id: \.self) { question in
                if question != questions.first { Divider().padding(.leading, 20) }
                QuestionRow(question: question, showWidgets: $showWidgets)
            }
        }
        .aboutCard(radius: 28)
    }
}

/// Une question ; la toucher ouvre sa réponse dessous, ou la referme.
private struct QuestionRow: View {
    let question: AboutQuestion
    @Binding var showWidgets: Bool
    @State private var isOpen = false
    @Environment(\.accessibilityReduceMotion) private var isStill

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(isStill ? nil : .snappy(duration: 0.35)) { isOpen.toggle() }
            } label: {
                HStack(spacing: 14) {
                    BalancedLines { Text(question.title).aboutText(18, lineHeight: 24, weight: .semibold, design: .rounded) }
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(Color.appAccent)
                        .rotationEffect(.degrees(isOpen ? 180 : 0))
                        .frame(width: 26)
                }
                .padding(.leading, 20)
                .padding(.trailing, 16)
                .padding(.vertical, 15)
                .frame(minHeight: 70)
                .contentShape(.rect)
            }
            .buttonStyle(.plain)
            .accessibilityValue(isOpen ? "ouverte" : "fermée")
            if isOpen {
                answer
                    .padding(.horizontal, 20)
                    .padding(.bottom, 20)
                    .transition(.opacity)
            }
        }
        .clipped()
    }

    private var answer: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(question.answer(phone: .iphone) ?? "")
                .aboutText(17, lineHeight: 25)
                .fixedSize(horizontal: false, vertical: true)
            if question == .widgets {
                Button(About.shared.WIDGET_GALLERY) { showWidgets = true }
                    .aboutText(17, lineHeight: 25, weight: .semibold)
                    .foregroundStyle(Color.appAccent)
                    .buttonStyle(.plain)
            }
        }
    }
}

/// Ouvre un message déjà commencé dans la messagerie du téléphone ; sans messagerie, donne l'adresse.
private struct WriteButton: View {
    @State private var hasNoMailApp = false
    @Environment(\.openURL) private var openURL

    var body: some View {
        Button(action: write) {
            HStack(spacing: 10) {
                Image(systemName: "envelope.fill")
                Text(About.shared.WRITE)
            }
            .aboutText(19, lineHeight: 24, weight: .semibold, design: .rounded)
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity, minHeight: 58)
            .background(Color.appAccent, in: .capsule)
        }
        .buttonStyle(.plain)
        .alert(About.shared.NO_MAIL_APP, isPresented: $hasNoMailApp) {
            Button(About.shared.COPY_MAIL) { UIPasteboard.general.string = About.shared.MAIL }
            Button("Fermer", role: .cancel) {}
        } message: {
            Text(About.shared.MAIL)
        }
    }

    private func write() {
        let phone = UIDevice.current
        let link = About.shared.mailLink(version: Bundle.main.version, device: "\(phone.model), \(phone.systemName) \(phone.systemVersion)")
        openURL(.trusted(link)) { hasNoMailApp = !$0 }
    }
}

// MARK: - Les remerciements et les crédits

private struct Credits: View {
    var body: some View {
        let credits = About.shared.credits(phone: .iphone, version: Bundle.main.version, showsPortrait: AboutImage.portrait.isInApp)
        VStack(spacing: 14) {
            BalancedLines { Text(About.shared.THANKS).aboutText(17, lineHeight: 25) }
            ForEach(credits, id: \.self) { paragraph in
                BalancedLines { Text(linked(paragraph)).aboutText(15, lineHeight: 22) }
                    .foregroundStyle(.secondary)
            }
        }
        .multilineTextAlignment(.center)
        .tint(Color.appAccent)
        .frame(maxWidth: .infinity)
    }

    /// Une phrase dont certains morceaux s'ouvrent.
    private func linked(_ pieces: [TextPiece]) -> AttributedString {
        pieces.reduce(into: AttributedString()) { sentence, piece in
            var part = AttributedString(piece.text)
            if let address = piece.address {
                part.link = .trusted(address)
                part.inlinePresentationIntent = .stronglyEmphasized
            }
            sentence += part
        }
    }
}

private extension Bundle {
    var version: String { infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0" }
}

// MARK: - Le style de la page

extension CGFloat {
    /// Sur un petit téléphone, les marges et les grands textes se resserrent un peu.
    var isNarrow: Bool { self <= 400 }
}

/// Un texte dont les lignes ont des longueurs voisines : il prend la plus petite largeur qui ne lui ajoute pas de ligne.
struct BalancedLines: Layout {
    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout Void) -> CGSize {
        guard let text = subviews.first else { return .zero }
        let whole = text.sizeThatFits(ProposedViewSize(width: proposal.width, height: nil))
        var tooNarrow = whole.width / 2
        var width = whole.width
        while width - tooNarrow > 3 {
            let middle = (tooNarrow + width) / 2
            let isTaller = text.sizeThatFits(ProposedViewSize(width: middle, height: nil)).height > whole.height
            if isTaller { tooNarrow = middle } else { width = middle }
        }
        return CGSize(width: width, height: whole.height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout Void) {
        // Un point de plus : arrondie, sa largeur pourrait ne plus suffire
        subviews.first?.place(at: bounds.origin, proposal: ProposedViewSize(width: bounds.width + 1, height: nil))
    }
}

private struct AboutText: ViewModifier {
    @ScaledMetric private var size: CGFloat
    private let interline: CGFloat
    private let weight: Font.Weight
    private let design: Font.Design

    init(size: CGFloat, lineHeight: CGFloat, weight: Font.Weight, design: Font.Design) {
        _size = ScaledMetric(wrappedValue: size, relativeTo: size > 30 ? .largeTitle : size > 22 ? .title : .body)
        interline = max(0, lineHeight / size - Self.natural)
        self.weight = weight
        self.design = design
    }

    func body(content: Content) -> some View {
        content
            .font(.system(size: size, weight: weight, design: design))
            .lineSpacing(interline * size)
    }

    /// La hauteur d'une ligne dans la police du téléphone, en part de sa taille.
    private static let natural: CGFloat = 1.193
}

extension View {
    /// Un texte de la page : `size` est sa taille quand celle des textes du téléphone n'a pas été changée.
    func aboutText(_ size: CGFloat, lineHeight: CGFloat, weight: Font.Weight = .regular, design: Font.Design = .default) -> some View {
        modifier(AboutText(size: size, lineHeight: lineHeight, weight: weight, design: design))
    }

    fileprivate func aboutCard(radius: CGFloat) -> some View {
        frame(maxWidth: .infinity, alignment: .leading)
            .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: radius, style: .continuous))
    }
}

#Preview {
    AboutView(showWidgets: .constant(false))
}
