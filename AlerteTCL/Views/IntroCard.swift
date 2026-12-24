import Shared
import SwiftUI

/// La carte du bas à une étape de l'accueil : son contenu, puis ses boutons.
struct IntroCard<Content: View>: View {
    let step: IntroStep
    let followsLines: Bool
    let onMain: () -> Void
    let onSkip: () -> Void
    @ViewBuilder let content: Content

    var body: some View {
        VStack(spacing: 0) {
            content
            VStack(spacing: 10) {
                if let title = step.main(followsLines: followsLines) { button(title, isMain: true, action: onMain) }
                if let title = step.skip(followsLines: followsLines) { button(title, isMain: false, action: onSkip) }
            }
            .padding(.top, 16)
        }
        .frame(maxWidth: 520)
        .padding(.horizontal, 24)
        .frame(maxWidth: .infinity)
    }

    private func button(_ title: String, isMain: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.body.weight(.semibold))
                .foregroundStyle(isMain ? Color.white : Color.appAccent)
                .frame(maxWidth: .infinity, minHeight: 54)
                .background(isMain ? Color.appAccent : Color.appNeutralFill, in: Capsule())
        }
        .buttonStyle(.plain)
    }
}

struct IntroText: View {
    let step: IntroStep

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(step.title)
                .font(.title.weight(.bold))
                .accessibilityAddTraits(.isHeader)
            Text(step.body)
                .font(.body)
                .foregroundStyle(.secondary)
        }
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, 28)
        .padding(.bottom, 8)
    }
}

/// Le texte de l'étape des lignes, puis toutes les lignes du réseau, à toucher pour les suivre aussitôt : tout défile
/// ensemble.
struct IntroLines: View {
    /// Une ligne vient d'être suivie, ou ne l'est plus.
    let onChoose: (_ line: String, _ isChosen: Bool, _ network: TimetableIndex) -> Void
    @EnvironmentObject private var viewModel: AlertViewModel
    @State private var network: TimetableIndex? = TimetableService.companion.shared.currentIndex
    @State private var attempt = 0
    @State private var hasFailed = false

    var body: some View {
        ScrollView {
            IntroText(step: .lines)
            if let network {
                grid(network)
            } else if hasFailed {
                VStack(spacing: 12) {
                    Text("La liste des lignes n'a pas pu être chargée.")
                        .multilineTextAlignment(.center)
                    Button("Réessayer") { attempt += 1 }
                        .fontWeight(.semibold)
                        .tint(Color.appAccent)
                }
                .padding(.top, 32)
            } else {
                ProgressView()
                    .padding(.top, 32)
            }
        }
        .scrollIndicators(.hidden)
        .task(id: attempt) {
            hasFailed = false
            do {
                network = try await TimetableService.companion.shared.fetchIndex()
            } catch {
                hasFailed = true
            }
        }
    }

    private func grid(_ network: TimetableIndex) -> some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 52), spacing: 8)], spacing: 4) {
            ForEach(viewModel.lineSections(index: network), id: \.title) { section in
                Section {
                    ForEach(section.lines, id: \.self) { line in
                        LineTile(line: line, isFollowed: viewModel.isSubscribed(to: TransportLine(named: line))) { isChosen in
                            if isChosen { viewModel.follow(line: line) } else { viewModel.unfollow(line: line) }
                            onChoose(line, isChosen, network)
                        }
                    }
                } header: {
                    Text(section.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(.secondary)
                        .accessibilityAddTraits(.isHeader)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(.top, 12)
                        .padding(.bottom, 4)
                }
            }
        }
    }
}

/// Le badge d'une ligne, cerclé et coché quand elle est suivie.
private struct LineTile: View {
    let line: String
    let isFollowed: Bool
    let onToggle: (Bool) -> Void

    var body: some View {
        Button { onToggle(!isFollowed) } label: {
            LineSquareBadge(line: line, size: 44)
                .padding(4)
                .overlay {
                    RoundedRectangle(cornerRadius: 13, style: .continuous)
                        .strokeBorder(Color.appAccent, lineWidth: 2.5)
                        .opacity(isFollowed ? 1 : 0)
                }
                .overlay(alignment: .topTrailing) {
                    Image(systemName: "checkmark.circle.fill")
                        .font(.system(size: 20, weight: .bold))
                        .symbolRenderingMode(.palette)
                        .foregroundStyle(Color.white, Color.appAccent)
                        .offset(x: 6, y: -6)
                        .scaleEffect(isFollowed ? 1 : 0.2)
                        .opacity(isFollowed ? 1 : 0)
                }
                .animation(.spring(duration: 0.3), value: isFollowed)
        }
        .buttonStyle(.plain)
        .sensoryFeedback(.selection, trigger: isFollowed)
        .accessibilityAddTraits(isFollowed ? .isSelected : [])
    }
}
