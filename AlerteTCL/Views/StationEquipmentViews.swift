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

/// En haut de la fiche d'un arrêt : combien d'équipements y sont hors service ; la toucher dit lesquels.
struct StopEquipmentCard: View {
    let title: String
    let notices: [EquipmentNotice]
    @State private var isOpen = false

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button { withAnimation { isOpen.toggle() } } label: {
                HStack(spacing: 10) {
                    EquipmentSymbol(isLift: notices.contains(where: \.isLift))
                    Text(title)
                        .font(.subheadline.weight(.semibold))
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
                ForEach(Array(notices.enumerated()), id: \.offset) { _, notice in
                    Divider()
                    EquipmentNoticeView(notice: notice)
                        .padding(.vertical, 13)
                }
            }
        }
        .padding(.horizontal, 14)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
    }
}

/// Un équipement hors service : ce qu'il relie, quand il revient et le conseil de TCL pour s'en passer.
private struct EquipmentNoticeView: View {
    let notice: EquipmentNotice

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(notice.title)
                .font(.subheadline.weight(.semibold))
            if let place = notice.place { Text(place) }
            if let back = notice.back { Text(back).foregroundStyle(.secondary) }
            if let advice = notice.advice { Text(advice).padding(.top, 4) }
        }
        .font(.subheadline)
        .fixedSize(horizontal: false, vertical: true)
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}

/// Sur la page d'une ligne : ses stations dont un ascenseur est hors service.
struct LineLiftsSection: View {
    let stations: [StationLifts]

    var body: some View {
        if !stations.isEmpty {
            LinesSectionTitle(text: StationNews.companion.LINE_TITLE) { EmptyView() }
            ForEach(stations, id: \.station) { station in
                VStack(alignment: .leading, spacing: 10) {
                    HStack(spacing: 10) {
                        EquipmentSymbol(isLift: true)
                        Text(station.station)
                            .font(.headline)
                    }
                    ForEach(Array(station.notices.enumerated()), id: \.offset) { index, notice in
                        if index > 0 { Divider() }
                        EquipmentNoticeView(notice: notice)
                    }
                }
                .linesCard()
            }
        }
    }
}

private struct EquipmentSymbol: View {
    let isLift: Bool

    var body: some View {
        Image(systemName: isLift ? "arrow.up.arrow.down.square.fill" : "stairs")
            .font(.title3)
            .foregroundStyle(Color.appWarning)
            .accessibilityHidden(true)
    }
}
