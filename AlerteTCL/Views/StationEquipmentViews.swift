import Shared
import SwiftUI

// MARK: - Ascenseurs et escaliers mécaniques hors service
//
// Tout ce qui s'écrit vient de `StationNews` (module partagé). Règles dans DESIGN.md (« Ascenseurs et escaliers mécaniques »).
// Parité Android : StationEquipmentViews.kt.

extension View {
    /// Tient à jour les équipements hors service tant que la vue est à l'écran ; sans réponse, la dernière lecture reste.
    func readsStationNews(into news: Binding<StationNews?>) -> some View {
        task {
            while !Task.isCancelled {
                if let latest = try? await StationNewsService.companion.shared.fetch() { news.wrappedValue = latest }
                await NetworkConfiguration.pause(milliseconds: 60_000)
            }
        }
    }
}

/// Sous le nom d'un arrêt, quand un ascenseur y est hors service : le toucher mène à ce qu'on en sait, sous les passages.
struct StopLiftAlert: View {
    let text: String
    let onShowDetails: () -> Void

    var body: some View {
        Button(action: onShowDetails) {
            HStack(spacing: 6) {
                EquipmentSymbol(isLift: true)
                Text(text)
                    .font(.subheadline.weight(.semibold))
                    .multilineTextAlignment(.leading)
            }
            .padding(.vertical, 6)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityHint("Affiche les détails")
    }
}

/// Sous les passages d'un arrêt, une section de la liste : ses ascenseurs hors service, puis ses escaliers mécaniques, repliés.
struct StopEquipmentCard: View {
    /// La première rangée, où mène « Ascenseur hors service ».
    static let firstRow = "équipements"
    let equipment: StopEquipment
    @State private var isOpen = false

    var body: some View {
        Section {
            ForEach(Array(equipment.lifts.enumerated()), id: \.offset) { index, notice in
                StopSheetRow {
                    EquipmentSymbol(isLift: true)
                } content: {
                    EquipmentNoticeView(notice: notice)
                }
                .id(index == 0 ? Self.firstRow : "\(Self.firstRow) \(index)")
            }
            if let title = equipment.escalatorsTitle {
                EquipmentToggle(isOpen: $isOpen) {
                    StopSheetRow {
                        EquipmentSymbol(isLift: false)
                    } content: {
                        Text(title).font(.headline)
                    }
                }
                if isOpen {
                    ForEach(Array(equipment.escalators.enumerated()), id: \.offset) { _, notice in
                        // Le signe est celui de la rangée du dessus, dont celles-ci sont la suite
                        StopSheetRow { Color.clear.frame(height: 1) } content: { EquipmentNoticeView(notice: notice) }
                            .listRowSeparator(.hidden, edges: .top)
                    }
                }
            }
        }
    }
}

/// Une rangée de la page d'une ligne, qui déplie des équipements hors service.
private struct EquipmentRow<Title: View>: View {
    let notices: [EquipmentNotice]
    @ViewBuilder let title: Title
    @State private var isOpen = false

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            EquipmentToggle(isOpen: $isOpen) { title.padding(.vertical, 13) }
            if isOpen {
                VStack(alignment: .leading, spacing: 14) {
                    ForEach(Array(notices.enumerated()), id: \.offset) { _, notice in EquipmentNoticeView(notice: notice) }
                }
                .padding(.bottom, 14)
            }
        }
    }
}

/// Ce qu'on touche pour déplier des équipements, et son chevron.
private struct EquipmentToggle<Title: View>: View {
    @Binding var isOpen: Bool
    @ViewBuilder let title: Title

    var body: some View {
        Button { withAnimation { isOpen.toggle() } } label: {
            HStack(spacing: 10) {
                title
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Image(systemName: "chevron.down")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.tertiary)
                    .rotationEffect(.degrees(isOpen ? 180 : 0))
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityValue(isOpen ? "Détails affichés" : "Détails masqués")
    }
}

/// Un équipement hors service : ce qu'il relie, quand il revient et comment s'en passer.
private struct EquipmentNoticeView: View {
    let notice: EquipmentNotice

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            if let title = notice.title { Text(title).font(.headline) }
            if let place = notice.place { Text(place) }
            if let back = notice.back { note(back) }
            ForEach(Array(notice.advice.enumerated()), id: \.offset) { _, advice in
                note(advice.label).padding(.top, 7)
                Text(advice.text)
            }
        }
        .font(.subheadline)
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }

    private func note(_ text: String) -> some View {
        Text(text).foregroundStyle(.secondary)
    }
}

/// Sur la page d'une ligne : ses stations dont un ascenseur est hors service ; en toucher une dit lequel et comment s'en passer.
struct LineLiftsSection: View {
    let stations: [StationLifts]

    var body: some View {
        if !stations.isEmpty {
            LinesSectionTitle(text: StationNews.companion.LINE_TITLE) { EmptyView() }
            VStack(spacing: 0) {
                ForEach(stations, id: \.station) { station in
                    if station.station != stations.first?.station { Divider() }
                    EquipmentRow(notices: station.notices) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(station.station).font(.body.weight(.semibold))
                            if let note = station.note { Text(note).font(.subheadline).foregroundStyle(.secondary) }
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
            .padding(.horizontal, 16)
        }
    }
}

private struct EquipmentSymbol: View {
    let isLift: Bool

    var body: some View {
        Image(systemName: isLift ? "arrow.up.arrow.down.square.fill" : "stairs")
            .font(.body)
            .foregroundStyle(Color.appWarning)
            .accessibilityHidden(true)
    }
}
