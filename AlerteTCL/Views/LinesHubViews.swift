import SwiftUI
import Shared

// MARK: - « Lignes et horaires »
//
// La feuille ouverte par la capsule de la carte Transport : la recherche d'une ligne ou d'un arrêt,
// « Mes lignes », les coupures annoncées et toutes les lignes, puis la page de chaque ligne
// (`LinePageView.swift`). Tout ce qui est écrit ou décidé vient de `LinesHub` et `NetworkCuts` (module
// partagé) : ces vues ne font que dessiner. Règles dans DESIGN.md (« Lignes et horaires »).

/// Pages empilées dans une feuille de lignes.
enum LinesRoute: Hashable {
    case line(String)
    case upcoming
    case stops(line: String, direction: TimetableDirectionSummary)
}

/// Ce qu'un lien (widget Trafic, notification d'une alerte) ouvre dans « Lignes et horaires ».
enum LinesLink: Equatable {
    case hub
    case line(String)
}

/// Pile de navigation d'une feuille de lignes (« Lignes et horaires », page d'une ligne touchée sur la
/// carte) : chaque page garde « Fermer », qui referme la feuille entière.
struct LinesStack<Root: View>: View {
    @Binding var path: [LinesRoute]
    @ViewBuilder let root: () -> Root
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack(path: $path) {
            closable(root())
                .navigationDestination(for: LinesRoute.self) { route in
                    closable(destination(route))
                }
        }
    }

    @ViewBuilder
    private func destination(_ route: LinesRoute) -> some View {
        switch route {
        case .line(let line): LinePage(line: line)
        case .upcoming: UpcomingCutsPage()
        case .stops(let line, let direction): LineStopsView(line: line, direction: direction)
        }
    }

    private func closable(_ content: some View) -> some View {
        content.toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button("Fermer") { dismiss() }
                    .fontWeight(.semibold)
            }
        }
    }
}

// MARK: - Badge de ligne avec son signe

/// Badge carré d'une ligne dans les listes, avec le signe de sa coupure en haut à droite quand
/// la ligne est touchée. Le numéro suit la taille du texte du téléphone et n'est jamais coupé.
struct LineSquareBadge: View {
    let line: String
    let size: CGFloat
    var sign: NetworkCuts.Sign? = nil
    @ObservedObject private var palette = LinePaletteObserver.shared

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: size * 0.22, style: .continuous)
        Text(line)
            .lineBadgeFont(size: size * 0.36, weight: .heavy)
            .foregroundStyle(LineColorHelper.textColor(for: line))
            .padding(.horizontal, size * 0.1)
            .frame(minWidth: size, minHeight: size)
            .background(LineColorHelper.backgroundColor(for: line), in: shape)
            .overlay { if LineColorHelper.needsBorder(for: line) { shape.strokeBorder(Color.appNeutralBorder, lineWidth: 1) } }
            .overlay(alignment: .topTrailing) {
                if let sign {
                    let diameter = CGFloat(MapStyle.shared.cutSignDiameter(badge: Double(size)))
                    CutSignDot(sign: sign, diameter: diameter)
                        .offset(x: diameter * 0.45, y: -diameter * 0.45)
                }
            }
            .layoutPriority(1)
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(NetworkCuts.shared.lineName(line: line))
    }
}

// MARK: - Capsule de la carte

/// Entrée de « Lignes et horaires » en bas à gauche de la carte : le titre, puis jusqu'à trois lignes
/// suivies touchées avec leur signe, et « +N » pour les autres.
struct LinesCapsule: View {
    let nowEpoch: Int64
    let action: () -> Void
    @EnvironmentObject private var viewModel: AlertViewModel

    var body: some View {
        let capsule = LinesHub.shared.capsule(myLines: viewModel.myLines(nowEpoch: nowEpoch))
        Button(action: action) {
            ViewThatFits(in: .horizontal) {
                content(capsule, withTitle: true)
                content(capsule, withTitle: false)
            }
            .frame(height: 50)
            .glassSurface(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Lignes et horaires")
    }

    private func content(_ capsule: LinesHub.Capsule, withTitle: Bool) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "list.bullet")
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(Color.appAccent)
            if withTitle {
                Text("Lignes et horaires")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(.primary)
                    .lineLimit(1)
                    .fixedSize()
            }
            ForEach(capsule.badges, id: \.line) { badge in
                LineSquareBadge(line: badge.line, size: 26, sign: badge.sign)
                    .padding(.trailing, 3)
            }
            if capsule.more > 0 {
                Text("+\(capsule.more)")
                    .font(.system(size: 13, weight: .bold))
                    .foregroundStyle(.primary)
            }
        }
        .padding(.leading, 15)
        .padding(.trailing, capsule.badges.isEmpty ? 18 : 12)
        .fixedSize()
    }
}

// MARK: - Feuille

/// Premier écran de « Lignes et horaires ». [onStop] ouvre sur la carte l'arrêt trouvé par la recherche.
struct LinesHubView: View {
    /// Ses arrêts peuvent arriver pendant que la feuille est ouverte.
    @ObservedObject var stopsViewModel: TransitStopViewModel
    let onStop: (LinesHub.SearchStop) -> Void
    /// Hauteur de la feuille : la recherche la déploie, pour garder la place des résultats au-dessus du clavier.
    @Binding var detent: PresentationDetent
    @EnvironmentObject private var viewModel: AlertViewModel
    @State private var query = ""
    @State private var searching = false
    @State private var editing = false

    var body: some View {
        let now = Int64(Date().timeIntervalSince1970)
        let signs = viewModel.lineSigns(nowEpoch: now)
        ScrollView {
            // Paresseuse : les familles de lignes sous l'écran ne se construisent qu'en y descendant.
            LazyVStack(alignment: .leading, spacing: 0) {
                if query.trimmingCharacters(in: .whitespaces).isEmpty {
                    myLines(now: now)
                    upcomingRow(now: now)
                    allLines(signs: signs)
                } else {
                    LinesSearchResults(
                        results: LinesHub.shared.search(query: query, lines: viewModel.timetableIndex?.lines ?? [], stops: stopsViewModel.searchStops),
                        query: query,
                        signs: signs,
                        onStop: onStop
                    )
                }
            }
            .padding(.bottom, 32)
        }
        .background(Color(.systemGroupedBackground))
        .refreshable {
            await viewModel.loadAlerts()
            await viewModel.loadNetworkCuts()
        }
        .navigationTitle("Lignes et horaires")
        .navigationBarTitleDisplayMode(.inline)
        .searchable(text: $query, isPresented: $searching, placement: .navigationBarDrawer(displayMode: .always), prompt: "Ligne, arrêt ou terminus")
        .autocorrectionDisabled()
        .onChange(of: searching) { _, active in if active { detent = .large } }
        .task { _ = try? await TimetableService.companion.shared.fetchIndex() }
    }

    // MARK: Mes lignes

    @ViewBuilder
    private func myLines(now: Int64) -> some View {
        let followed = viewModel.followedLines
        LinesSectionTitle(text: "Mes lignes") {
            if !followed.isEmpty {
                Button(editing ? "OK" : "Modifier") { withAnimation { editing.toggle() } }
                    .font(.body.weight(editing ? .semibold : .regular))
            }
        }
        if followed.isEmpty {
            // La mascotte montre à quoi sert la cloche
            PictureAndText {
                FilmView(film: .bell)
            } text: {
                Text("Suivez une ligne avec la cloche de sa page : elle s'affichera ici avec ce qui s'y passe, et une notification vous préviendra quand elle sera perturbée.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .linesGroup()
        } else if editing {
            LinesGroup(viewModel.myLines(nowEpoch: now)) { state in
                HStack(spacing: 12) {
                    Button {
                        withAnimation { viewModel.unfollow(line: state.line) }
                    } label: {
                        Image(systemName: "minus.circle.fill")
                            .font(.title2)
                            .symbolRenderingMode(.palette)
                            .foregroundStyle(Color.white, Color.appError)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Ne plus suivre \(state.name)")
                    LineSignRow(line: state.line, sign: state.sign, title: state.name, text: state.text, chevron: false)
                }
                .padding(.leading, 16)
            }
        } else {
            let summary = LinesHub.shared.myLinesSummary(myLines: viewModel.myLines(nowEpoch: now))
            let calm = summary.calmText.map { [MyLinesRow.calm(text: $0, lines: summary.calm, isKnown: summary.isKnown)] } ?? []
            LinesGroup(summary.touched.map(MyLinesRow.touched) + calm) { row in
                switch row {
                case .touched(let state):
                    // Le badge dit déjà quelle ligne : seule sa phrase s'écrit.
                    NavigationLink(value: LinesRoute.line(state.line)) {
                        LinesRow(chevron: true) {
                            LineSquareBadge(line: state.line, size: 36, sign: state.sign)
                        } text: {
                            Text(state.text)
                                .font(.subheadline)
                        }
                        .padding(.leading, 16)
                    }
                    .buttonStyle(.plain)
                case .calm(let text, let lines, let isKnown):
                    CalmLinesRow(text: text, lines: lines, isKnown: isKnown)
                }
            }
        }
    }

    // MARK: Coupures annoncées

    @ViewBuilder
    private func upcomingRow(now: Int64) -> some View {
        let days = viewModel.upcomingDays(nowEpoch: now)
        if let summary = NetworkCuts.shared.upcomingSummary(days: days) {
            NavigationLink(value: LinesRoute.upcoming) {
                LinesRow(chevron: true) {
                    Image(systemName: "calendar")
                        .font(.system(size: 19, weight: .medium))
                        .foregroundStyle(.primary)
                        .frame(width: 36, height: 36)
                        .background(Color.appNeutralFill, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                } text: {
                    Text("Coupures annoncées")
                        .font(.body.weight(.semibold))
                    Text(summary)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
                .padding(.leading, 16)
            }
            .buttonStyle(.plain)
            .linesGroup()
            .padding(.top, 14)
        }
    }

    // MARK: Toutes les lignes

    @ViewBuilder
    private func allLines(signs: [String: NetworkCuts.Sign]) -> some View {
        if let index = viewModel.timetableIndex {
            LinesSectionTitle(text: "Toutes les lignes") { EmptyView() }
                .padding(.top, 14)
            ForEach(viewModel.lineSections(index: index), id: \.title) { section in
                HStack(spacing: 10) {
                    VehicleIllustration(model: section.vehicle, place: .lineFamily)
                    Text(section.title)
                        .font(.headline)
                }
                .padding(.horizontal, 16)
                .padding(.top, 16)
                .padding(.bottom, 10)
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 50), spacing: 6)], spacing: 14) {
                    ForEach(section.lines, id: \.self) { line in
                        NavigationLink(value: LinesRoute.line(line)) {
                            LineSquareBadge(line: line, size: 44, sign: signs[line.uppercased()])
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 16)
            }
        } else {
            ProgressView()
                .frame(maxWidth: .infinity)
                .padding(.top, 32)
        }
    }
}

/// Une rangée de « Mes lignes » hors modification (`LinesHub.myLinesSummary`).
private enum MyLinesRow {
    /// Une ligne qui a quelque chose à dire : coupée, perturbée, ou coupée plus tard dans la journée.
    case touched(LinesHub.LineState)
    /// Toutes celles qui circulent normalement, ou dont l'application ne sait rien.
    case calm(text: String, lines: [String], isKnown: Bool)
}

/// Les lignes suivies qui n'ont rien à dire, sur une seule rangée : la phrase, puis leurs badges,
/// chacun ouvrant la page de sa ligne.
private struct CalmLinesRow: View {
    let text: String
    let lines: [String]
    let isKnown: Bool

    var body: some View {
        LinesRow {
            Image(systemName: isKnown ? "checkmark" : "questionmark")
                .font(.system(size: 17, weight: .semibold))
                .foregroundStyle(isKnown ? Color.appSuccess : Color.secondary)
                .frame(width: 36, height: 36)
                .background(Color.appNeutralFill, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
        } text: {
            Text(text)
                .font(.subheadline)
                .foregroundStyle(.secondary)
            FlowLayout(spacing: 2) {
                ForEach(lines, id: \.self) { line in
                    NavigationLink(value: LinesRoute.line(line)) {
                        LineSquareBadge(line: line, size: 30)
                            .padding(3)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.leading, -3)
            .padding(.top, 2)
        }
        .padding(.leading, 16)
    }
}

// MARK: - Recherche

/// Résultats de « Ligne, arrêt ou terminus » : les arrêts (ouverts sur la carte), puis les lignes.
private struct LinesSearchResults: View {
    let results: LinesHub.SearchResults
    let query: String
    let signs: [String: NetworkCuts.Sign]
    let onStop: (LinesHub.SearchStop) -> Void

    var body: some View {
        if results.isEmpty {
            NothingFound(text: LinesHub.shared.nothingFound(query: query))
        }
        if !results.stops.isEmpty {
            LinesSectionTitle(text: "Arrêts") { EmptyView() }
            LinesGroup(results.stops) { stop in
                Button { onStop(stop) } label: {
                    LinesRow(chevron: true) {
                        Image(systemName: "mappin")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(.secondary)
                            .frame(width: 36, height: 36)
                            .background(Color.appNeutralFill, in: Circle())
                    } text: {
                        Text(stop.place.nom)
                            .font(.body.weight(.semibold))
                        FlowLayout(spacing: 5) {
                            ForEach(stop.place.allLines, id: \.self) { line in
                                LineSquareBadge(line: line, size: 22, sign: signs[line.uppercased()])
                                    .padding(.trailing, 2)
                            }
                        }
                        .padding(.top, 4)
                    }
                    .padding(.leading, 16)
                }
                .buttonStyle(.plain)
            }
        }
        if !results.lines.isEmpty {
            LinesSectionTitle(text: "Lignes") { EmptyView() }
            LinesGroup(results.lines) { summary in
                NavigationLink(value: LinesRoute.line(summary.line)) {
                    LineSignRow(
                        line: summary.line, sign: signs[summary.line.uppercased()],
                        title: NetworkCuts.shared.lineName(line: summary.line), text: LinesHub.shared.termini(line: summary)
                    )
                    .padding(.leading, 16)
                }
                .buttonStyle(.plain)
            }
        }
    }
}

// MARK: - Coupures annoncées

/// Ce que TCL a déjà publié pour plus tard, jour par jour : les lignes suivies d'abord, et les lignes
/// d'un même évènement sur une seule carte.
struct UpcomingCutsPage: View {
    @EnvironmentObject private var viewModel: AlertViewModel
    @State private var selectedTitle: String?

    var body: some View {
        let days = viewModel.upcomingDays(nowEpoch: Int64(Date().timeIntervalSince1970))
        let day = days.first { $0.title == selectedTitle } ?? days.first
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                Text("Ce que TCL a déjà publié pour plus tard. Ce qui est coupé en ce moment est sur la carte.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(.horizontal, 20)
                    .padding(.top, 8)
                if let day {
                    dayChips(days, selected: day)
                    cards(of: day)
                } else {
                    Text("TCL n'a rien annoncé pour les prochains jours.")
                        .font(.body)
                        .padding(20)
                }
            }
            .padding(.bottom, 32)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle("Coupures annoncées")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func dayChips(_ days: [NetworkCuts.UpcomingDay], selected: NetworkCuts.UpcomingDay) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(days, id: \.title) { day in
                    let isSelected = day.title == selected.title
                    Button { selectedTitle = day.title } label: {
                        HStack(spacing: 6) {
                            Text(day.label)
                                .font(.subheadline.weight(.semibold))
                            if day.mine {
                                Circle()
                                    .fill(isSelected ? Color.white : Color.appAccent)
                                    .frame(width: 7, height: 7)
                                    .accessibilityLabel("Une de vos lignes")
                            }
                        }
                        .foregroundStyle(isSelected ? Color.white : Color.primary)
                        .padding(.horizontal, 14)
                        .frame(height: 36)
                        .background(isSelected ? Color.appAccent : Color(.secondarySystemGroupedBackground), in: Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
        }
    }

    @ViewBuilder
    private func cards(of day: NetworkCuts.UpcomingDay) -> some View {
        let mine = day.cards.filter(\.mine)
        let others = day.cards.filter { !$0.mine }
        Text(day.title)
            .font(.title3.weight(.bold))
            .padding(.horizontal, 20)
            .padding(.bottom, 4)
        if !mine.isEmpty {
            group(title: others.isEmpty ? nil : "Vos lignes", cards: mine)
        }
        if !others.isEmpty {
            group(title: mine.isEmpty ? nil : "Autres lignes", cards: others)
        }
    }

    @ViewBuilder
    private func group(title: String?, cards: [NetworkCuts.UpcomingCard]) -> some View {
        if let title {
            Text(title)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(.secondary)
                .padding(.horizontal, 20)
                .padding(.top, 12)
        }
        ForEach(Array(cards.enumerated()), id: \.offset) { _, card in
            if card.lines.count == 1, let line = card.lines.first {
                NavigationLink(value: LinesRoute.line(line)) { cardView(card, chevron: true) }
                    .buttonStyle(.plain)
            } else {
                cardView(card, chevron: false)
            }
        }
    }

    /// Une carte : les badges (chacun ouvre sa ligne quand il y en a plusieurs), l'heure, ce qui ne roulera
    /// pas quand il n'y a qu'une ligne, et la cause telle que TCL l'écrit.
    private func cardView(_ card: NetworkCuts.UpcomingCard, chevron: Bool) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .top) {
                FlowLayout(spacing: 8) {
                    ForEach(card.lines, id: \.self) { line in
                        if chevron {
                            LineSquareBadge(line: line, size: 30)
                        } else {
                            NavigationLink(value: LinesRoute.line(line)) { LineSquareBadge(line: line, size: 30) }
                                .buttonStyle(.plain)
                        }
                    }
                }
                if chevron {
                    Image(systemName: "chevron.right")
                        .font(.footnote.weight(.semibold))
                        .foregroundStyle(.tertiary)
                        .padding(.top, 8)
                }
            }
            Text(card.time)
                .font(.body.weight(.bold))
                .padding(.top, 10)
            if let detail = card.detail {
                Text(detail)
                    .font(.subheadline.weight(.medium))
                    .padding(.top, 6)
            }
            if let cause = card.cause {
                Text(cause)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .padding(.top, 4)
            }
        }
        .fixedSize(horizontal: false, vertical: true)
        .multilineTextAlignment(.leading)
        .padding(.horizontal, 16)
        .padding(.vertical, 14)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .padding(.horizontal, 16)
        .padding(.top, 10)
    }
}

// MARK: - Briques des listes

/// Titre d'une partie de la feuille, avec un bouton à droite (« Modifier »).
struct LinesSectionTitle<Trailing: View>: View {
    let text: String
    @ViewBuilder let trailing: () -> Trailing

    var body: some View {
        HStack(alignment: .firstTextBaseline) {
            Text(text)
                .font(.title3.weight(.bold))
            Spacer()
            trailing()
        }
        .padding(.horizontal, 20)
        .padding(.top, 18)
        .padding(.bottom, 8)
    }
}

/// Rangée d'une liste groupée : un visuel à gauche, un texte, et un chevron quand elle ouvre une page.
struct LinesRow<Leading: View, Content: View>: View {
    var chevron: Bool = false
    @ViewBuilder let leading: () -> Leading
    @ViewBuilder let text: () -> Content

    var body: some View {
        HStack(spacing: 14) {
            leading()
            VStack(alignment: .leading, spacing: 2) { text() }
                .multilineTextAlignment(.leading)
                .fixedSize(horizontal: false, vertical: true)
                .frame(maxWidth: .infinity, alignment: .leading)
            if chevron {
                Image(systemName: "chevron.right")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
            }
        }
        .padding(.trailing, 16)
        .padding(.vertical, 12)
        .contentShape(Rectangle())
    }
}

/// Une ligne dans une liste : son badge avec son signe, son nom et une phrase (comment elle circule, ou
/// ses terminus). Dans « Mes lignes » et la recherche.
struct LineSignRow: View {
    let line: String
    let sign: NetworkCuts.Sign?
    let title: String
    let text: String
    var chevron = true

    var body: some View {
        LinesRow(chevron: chevron) {
            LineSquareBadge(line: line, size: 36, sign: sign)
        } text: {
            Text(title)
                .font(.body.weight(.semibold))
            Text(text)
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
    }
}

/// Rangées séparées par un filet, dans un même bloc arrondi.
struct LinesGroup<Item, Row: View>: View {
    let items: [Item]
    @ViewBuilder let row: (Item) -> Row

    init(_ items: [Item], @ViewBuilder row: @escaping (Item) -> Row) {
        self.items = items
        self.row = row
    }

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(items.enumerated()), id: \.offset) { index, item in
                if index > 0 { Divider().padding(.leading, 66) }
                row(item)
            }
        }
        .linesGroup()
    }
}

extension View {
    /// Ce que toute feuille de lignes reçoit de la carte : les alertes, les véhicules (pour les fiches
    /// horaires) et « Voir sur la carte » d'une coupure annoncée.
    func linesSheet(alertViewModel: AlertViewModel, viewModel: LiveVehiclesViewModel, showCut: @escaping (NetworkCut) -> Void) -> some View {
        environmentObject(alertViewModel)
            .environment(\.showNetworkCut, showCut)
            .liveVehicles(from: viewModel)
            .presentationDragIndicator(.visible)
    }

    /// Fond d'un bloc de liste groupée.
    func linesGroup() -> some View {
        background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
            .padding(.horizontal, 16)
    }
}
