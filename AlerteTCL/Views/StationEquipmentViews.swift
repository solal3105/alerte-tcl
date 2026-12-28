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

/// Sous les passages d'un arrêt : ses ascenseurs hors service, puis ses escaliers mécaniques, repliés.
struct StopEquipmentCard: View {
    let equipment: StopEquipment
    /// La largeur du pictogramme et de l'écart qui le suit, à la taille de texte choisie.
    @ScaledMetric(relativeTo: .body) private var detailsIndent: CGFloat = 30

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(equipment.lifts.enumerated()), id: \.offset) { index, notice in
                if index > 0 { Divider() }
                HStack(alignment: .top, spacing: 10) {
                    EquipmentSymbol(isLift: true)
                    EquipmentNoticeView(notice: notice)
                }
                .padding(.vertical, 14)
            }
            if let title = equipment.escalatorsTitle {
                if !equipment.lifts.isEmpty { Divider() }
                EquipmentRow(notices: equipment.escalators, detailsIndent: detailsIndent) {
                    HStack(spacing: 10) {
                        EquipmentSymbol(isLift: false)
                        Text(title).font(.subheadline.weight(.semibold))
                    }
                }
            }
        }
        .padding(.horizontal, 14)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

/// Une rangée qui déplie des équipements hors service, alignés sur le texte de son titre (`detailsIndent`).
private struct EquipmentRow<Title: View>: View {
    let notices: [EquipmentNotice]
    var detailsIndent: CGFloat = 0
    @ViewBuilder let title: Title
    @State private var isOpen = false

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button { withAnimation { isOpen.toggle() } } label: {
                HStack(spacing: 10) {
                    title
                        .multilineTextAlignment(.leading)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    Image(systemName: "chevron.down")
                        .font(.footnote.weight(.bold))
                        .foregroundStyle(.tertiary)
                        .rotationEffect(.degrees(isOpen ? 180 : 0))
                }
                .padding(.vertical, 13)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityValue(isOpen ? "Détails affichés" : "Détails masqués")
            if isOpen {
                VStack(alignment: .leading, spacing: 14) {
                    ForEach(Array(notices.enumerated()), id: \.offset) { _, notice in EquipmentNoticeView(notice: notice) }
                }
                .padding(.leading, detailsIndent)
                .padding(.bottom, 14)
            }
        }
    }
}

/// Un équipement hors service : ce qu'il relie, quand il revient et comment s'en passer.
private struct EquipmentNoticeView: View {
    let notice: EquipmentNotice

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            if let title = notice.title { Text(title).fontWeight(.semibold) }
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
        Text(text).font(.footnote).foregroundStyle(.secondary)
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
