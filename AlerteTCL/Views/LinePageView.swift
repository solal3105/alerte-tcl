import SwiftUI
import Shared

// MARK: - Page d'une ligne
//
// Ouverte de « Lignes et horaires », d'une ligne en pointillés touchée sur la carte ou d'une notification :
// comment la ligne circule maintenant, ses coupures avec leur schéma et le message de TCL, ses horaires par sens,
// ce que TCL a annoncé, et la cloche pour la suivre. Textes et décisions : `LinesHub` et `NetworkCuts`
// (module partagé). Règles dans DESIGN.md (« Lignes et horaires »).

struct LinePage: View {
    let line: String
    @EnvironmentObject private var viewModel: AlertViewModel
    @Environment(\.showNetworkCut) private var showNetworkCut
    @State private var stationNews: StationNews?
    @State private var showOptions = false

    /// L'index peut arriver après la page, ouverte d'une notification : c'est lui qui dit que le C13 est un trolleybus.
    private var summary: TimetableLineSummary? { viewModel.timetableIndex?.line(name: line) }

    var body: some View {
        let now = Int64(Date().timeIntervalSince1970)
        let state = LinesHub.shared.state(file: viewModel.networkCuts, news: viewModel.news, line: line, nowEpoch: now)
        let blocks = NetworkCuts.shared.lineBlocks(file: viewModel.networkCuts, line: line, nowEpoch: now)
        let transportLine = TransportLine(named: line)
        let vehicle = VehicleModel.companion.ofLine(line: line)
        // Une alerte déjà lue comme coupure est dans son bloc, avec son message.
        let lineAlerts = LinesHub.shared.lineAlerts(
            alerts: viewModel.news.alerts, line: line, shownIds: Set(blocks.map(\.cut.id)), nowEpoch: now
        )
        let ongoing = viewModel.alerts(matching: lineAlerts.ongoing)
        let upcoming = viewModel.alerts(matching: lineAlerts.upcoming)
        let nothingAhead = LinesHub.shared.nothingAhead(state: state, blocks: blocks)
        let current = blocks.firstIndex { $0.phase == .now }
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                header(state: state, transportLine: transportLine)
                if current == nil {
                    LineNews(vehicle: vehicle, isDisrupted: state.isDisrupted) {
                        VStack(alignment: .leading, spacing: 6) {
                            LineStatusTitle(sign: state.sign, title: state.status, isKnown: state.isKnown)
                            Text(LinesHub.shared.calmText(state: state))
                                .font(.body)
                                .foregroundStyle(state.isDisrupted ? Color.primary : Color.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                    }
                    .linesCard()
                }
                ForEach(Array(blocks.enumerated()), id: \.offset) { index, block in
                    CutLineBlockView(block: block, vehicle: index == current ? vehicle : nil, onShowOnMap: showOnMapAction(block, now: now))
                        .padding(.horizontal, 16)
                }
                ForEach(ongoing) { alert in
                    TCLAlertCard(alert: alert, isUpcoming: false)
                }
                timetables(state: state)
                LineLiftsSection(stations: stationNews?.liftsOn(line: line, nowEpoch: now) ?? [])
                if !upcoming.isEmpty || nothingAhead != nil {
                    LinesSectionTitle(text: "À venir") { EmptyView() }
                }
                if upcoming.isEmpty, let nothingAhead {
                    Text(nothingAhead)
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .padding(.horizontal, 20)
                }
                ForEach(upcoming) { alert in
                    TCLAlertCard(alert: alert, isUpcoming: true)
                }
            }
            .padding(.bottom, 32)
        }
        .background(Color(.systemGroupedBackground))
        .navigationTitle(state.name)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            // Le nom est déjà en grand dans l'en-tête ; la barre garde le retour et « Fermer ».
            ToolbarItem(placement: .principal) { EmptyView() }
        }
        .sheet(isPresented: $showOptions) {
            SubscriptionOptionsSheet(line: transportLine, viewModel: viewModel)
        }
        .readsStationNews(into: $stationNews)
        .task {
            _ = try? await TimetableService.companion.shared.fetchIndex()
            #if DEBUG
            if DemoShowcase.current == "alertes-options" {
                try? await Task.sleep(nanoseconds: DemoShowcase.pushDelayNanoseconds)
                showOptions = true
            }
            #endif
        }
    }

    // MARK: En-tête

    private func header(state: LinesHub.LineState, transportLine: TransportLine) -> some View {
        HStack(spacing: 14) {
            LineSquareBadge(line: line, size: 56, sign: state.sign)
            VStack(alignment: .leading, spacing: 3) {
                Text(state.name)
                    .font(.title2.weight(.bold))
                if let summary {
                    Text(LinesHub.shared.termini(line: summary))
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                }
            }
            .fixedSize(horizontal: false, vertical: true)
            Spacer(minLength: 8)
            followButton(transportLine)
        }
        .padding(.horizontal, 20)
        .padding(.top, 8)
        .padding(.bottom, 4)
    }

    /// La cloche : « Suivre » ajoute la ligne à « Mes lignes » avec toutes ses notifications ; « Suivie »
    /// propose de choisir les notifications ou de ne plus la suivre.
    @ViewBuilder
    private func followButton(_ transportLine: TransportLine) -> some View {
        if viewModel.isSubscribed(to: transportLine) {
            Menu {
                Button { showOptions = true } label: {
                    Label("Choisir les notifications", systemImage: "slider.horizontal.3")
                }
                Button(role: .destructive) {
                    withAnimation { viewModel.unfollow(line: line) }
                } label: {
                    Label("Ne plus suivre", systemImage: "bell.slash")
                }
            } label: {
                followLabel(title: "Suivie", icon: "bell.fill")
            }
        } else {
            Button {
                withAnimation { viewModel.follow(line: line) }
                Task { await NotificationService.shared.requestPermission() }
            } label: {
                followLabel(title: "Suivre", icon: "bell")
            }
            .buttonStyle(.plain)
        }
    }

    private func followLabel(title: String, icon: String) -> some View {
        Label(title, systemImage: icon)
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(Color.appAccent)
            .padding(.horizontal, 13)
            .frame(height: 36)
            .background(Color.appNeutralFill, in: Capsule())
    }

    /// « Voir sur la carte » d'une coupure à venir qui a un tracé ; celle en cours est déjà sur la carte.
    private func showOnMapAction(_ block: NetworkCuts.LineBlock, now: Int64) -> (() -> Void)? {
        guard let showNetworkCut, block.phase != .now,
              NetworkCuts.shared.previewCut(cut: block.cut, nowEpoch: now) != nil else { return nil }
        return { showNetworkCut(block.cut) }
    }

    // MARK: Horaires

    @ViewBuilder
    private func timetables(state: LinesHub.LineState) -> some View {
        if let summary, !summary.directions.isEmpty {
            LinesSectionTitle(text: "Horaires") { EmptyView() }
            LinesGroup(summary.directions) { direction in
                NavigationLink(value: LinesRoute.stops(line: summary.line, direction: direction)) {
                    LinesRow(chevron: true) {
                        Image(systemName: "point.topleft.down.to.point.bottomright.curvepath")
                            .font(.system(size: 19, weight: .medium))
                            .foregroundStyle(.secondary)
                            .frame(width: 36, height: 36)
                    } text: {
                        Text("Vers \(direction.headsign)")
                            .font(.body.weight(.semibold))
                        Text(LinesHub.shared.directionNote(state: state, direction: direction))
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                    .padding(.leading, 16)
                }
                .buttonStyle(.plain)
            }
        }
    }
}

// MARK: - Briques

/// Ce qui se passe sur une ligne et, à côté, son véhicule : content quand elle circule, embêté quand elle est perturbée.
struct LineNews<Words: View>: View {
    let vehicle: VehicleModel
    let isDisrupted: Bool
    @ViewBuilder let text: Words

    var body: some View {
        PictureAndText(isPictureLast: true) {
            VehicleIllustration(model: vehicle, place: .linePage, isWorried: isDisrupted)
        } text: {
            text
        }
    }
}

/// Titre d'état d'une ligne ou d'une coupure : le pictogramme du signe de la coupure et le mot, en couleur, ou en gris tant qu'on n'en
/// sait rien.
struct LineStatusTitle: View {
    let sign: NetworkCuts.Sign?
    let title: String
    var isKnown = true

    var body: some View {
        Label {
            Text(title)
                .font(.headline)
        } icon: {
            Image(systemName: icon)
                .font(.headline)
        }
        .foregroundStyle(color)
    }

    private var icon: String {
        if sign == .stopped { return "minus.circle.fill" }
        if sign == .disrupted { return "exclamationmark.triangle.fill" }
        if sign == .later { return "clock.fill" }
        return isKnown ? "checkmark.circle.fill" : "questionmark.circle.fill"
    }

    private var color: Color {
        if sign == .stopped { return .appError }
        if sign == nil { return isKnown ? .appSuccess : .secondary }
        return .appWarning
    }
}

/// Texte de TCL replié sur trois lignes, avec « Lire tout le message » quand il est plus long.
struct ExpandableMessage: View {
    let text: String
    @State private var expanded = false
    @State private var truncated = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(text)
                .font(.subheadline)
                .lineLimit(expanded ? nil : 3)
                .fixedSize(horizontal: false, vertical: true)
                .background {
                    // Le texte entier, invisible, à la même largeur : plus haut que les trois lignes, il est coupé.
                    GeometryReader { limited in
                        Text(text)
                            .font(.subheadline)
                            .fixedSize(horizontal: false, vertical: true)
                            .frame(width: limited.size.width, alignment: .leading)
                            .background {
                                GeometryReader { full in
                                    Color.clear
                                        .onAppear { truncated = full.size.height > limited.size.height + 1 }
                                        .onChange(of: limited.size.width) { _, _ in truncated = full.size.height > limited.size.height + 1 }
                                }
                            }
                            .hidden()
                    }
                }
            if truncated && !expanded {
                Button("Lire tout le message") { withAnimation { expanded = true } }
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Color.appAccent)
                    .buttonStyle(.plain)
            }
        }
    }
}

/// Une alerte de TCL qui n'a pas été lue comme coupure : en cours ou à venir, son titre, son message
/// et jusqu'à quand.
struct TCLAlertCard: View {
    let alert: TCLAlert
    let isUpcoming: Bool

    var body: some View {
        let now = Int64(Date().timeIntervalSince1970)
        let accent: Color = isUpcoming ? .secondary : alert.severity.color
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 6) {
                Label(isUpcoming ? "À venir" : alert.severity.rawValue,
                      systemImage: isUpcoming ? "calendar.badge.clock" : alert.severity.icon)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(accent)
                Spacer(minLength: 4)
                if let debut = alert.debut {
                    Text(AlertDates.shared.startLabel(
                        epochSeconds: Int64(debut.timeIntervalSince1970), nowEpochSeconds: now
                    ))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                }
            }
            Text(alert.titre)
                .font(.body.weight(.semibold))
                .fixedSize(horizontal: false, vertical: true)
            if !alert.message.isEmpty {
                ExpandableMessage(text: alert.message)
            }
            if let fin = alert.fin {
                Label(
                    AlertDates.shared.endLabel(epochSeconds: Int64(fin.timeIntervalSince1970), nowEpochSeconds: now),
                    systemImage: "clock"
                )
                .font(.caption)
                .foregroundStyle(.secondary)
            }
        }
        .linesCard()
    }
}

extension View {
    /// Carte de la page d'une ligne.
    func linesCard() -> some View {
        padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .padding(.horizontal, 16)
    }
}

// MARK: - Notifications d'une ligne suivie

struct SubscriptionOptionsSheet: View {
    let line: TransportLine
    @ObservedObject var viewModel: AlertViewModel
    @Environment(\.dismiss) private var dismiss

    @State private var selectedTypes: Set<AlertSeverity>

    init(line: TransportLine, viewModel: AlertViewModel) {
        self.line = line
        self.viewModel = viewModel
        _selectedTypes = State(initialValue: viewModel.subscriptionService.getNotificationPreferences(for: line))
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 24) {
                VStack(spacing: 8) {
                    LineSquareBadge(line: line.displayName, size: 64)
                    Text("Notifications de la ligne \(line.displayName)")
                        .font(.headline)
                        .multilineTextAlignment(.center)
                        .padding(.top, 8)
                    Text("Choisissez les alertes de TCL qui vous préviennent.")
                        .font(.subheadline)
                        .foregroundStyle(.secondary)
                        .multilineTextAlignment(.center)
                }
                .padding(.top, 20)

                VStack(spacing: 12) {
                    ForEach(AlertSeverity.allCases) { severity in
                        NotificationTypeRow(severity: severity, isSelected: selectedTypes.contains(severity)) {
                            if selectedTypes.contains(severity) {
                                selectedTypes.remove(severity)
                            } else {
                                selectedTypes.insert(severity)
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)

                Spacer()

                Button {
                    if selectedTypes.isEmpty {
                        viewModel.subscriptionService.unsubscribe(from: line)
                    } else if viewModel.isSubscribed(to: line) {
                        viewModel.subscriptionService.updateNotificationPreferences(for: line, types: selectedTypes)
                    } else {
                        viewModel.subscriptionService.subscribe(to: line, notificationTypes: selectedTypes)
                    }
                    dismiss()
                } label: {
                    Text(selectedTypes.isEmpty ? "Ne plus suivre" : "Enregistrer")
                        .font(.headline)
                        .frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .tint(selectedTypes.isEmpty ? Color.appError : Color.appAccent)
                .controlSize(.large)
                .padding(.horizontal, 16)
                .padding(.bottom, 20)
            }
            .navigationTitle("Notifications")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Annuler") { dismiss() }
                }
            }
        }
    }
}

private struct NotificationTypeRow: View {
    let severity: AlertSeverity
    let isSelected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: severity.icon)
                    .font(.system(size: 18))
                    .foregroundStyle(severity.color)
                    .frame(width: 44, height: 44)
                    .background(severity.color.opacity(0.15), in: Circle())
                VStack(alignment: .leading, spacing: 2) {
                    Text(severity.rawValue)
                        .font(.body.weight(.medium))
                        .foregroundStyle(.primary)
                    Text(severity.summary)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                Spacer()
                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                    .font(.title2)
                    .foregroundStyle(isSelected ? severity.color : .secondary)
            }
            .padding(14)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
