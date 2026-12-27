import SwiftUI
import CoreLocation
import Shared

// MARK: - Ce qui est posé sur la carte Transport

/// Les bandeaux en haut, les messages d'état, « Lignes et horaires », les filtres et « Ma position ». Cette vue suit les véhicules ;
/// l'écran qui la porte (`LiveMapView`), non : ses feuilles se redessineraient à chaque position reçue.
struct LiveMapOverlay: View {
    @ObservedObject var viewModel: LiveVehiclesViewModel
    /// Coupure annoncée montrée sur la carte « comme elle sera », jusqu'à « Revenir au direct ».
    @Binding var cutPreview: NetworkCut?
    let cutsNow: Int64
    /// La fiche d'un arrêt est ouverte : le bandeau du véhicule ou de la ligne suivis se retire.
    let isStopOpen: Bool
    let onVehicle: (Vehicle) -> Void
    let onFilters: () -> Void
    let onErrors: () -> Void
    let onLines: () -> Void
    let onLocate: (CLLocationCoordinate2D) -> Void
    @EnvironmentObject private var alertViewModel: AlertViewModel

    var body: some View {
        VStack {
            // Filtres enregistrés qui ne laissent plus rien (ligne renumérotée, type sans véhicule) : le dire.
            if viewModel.filtersHideAllVehicles {
                FiltersHideAllBanner(onClear: { withAnimation { viewModel.clearFilters() } })
                    .padding(.top, 8)
                    .padding(.horizontal, 16)
                    .transition(.move(edge: .top).combined(with: .opacity))
            }

            // Aperçu d'une coupure annoncée : la carte ne montre pas maintenant, le bandeau le dit.
            if let preview = cutPreview {
                CutPreviewBanner(
                    cut: preview,
                    title: NetworkCuts.shared.previewTitle(cut: preview, nowEpoch: cutsNow) ?? NetworkCuts.shared.subject(cut: preview),
                    onClose: { withAnimation { cutPreview = nil } }
                )
                .padding(.top, 8)
                .padding(.horizontal, 16)
                .transition(.move(edge: .top).combined(with: .opacity))
            } else if !isStopOpen, let focus = viewModel.stopFocus, let vehicleId = focus.vehicleId {
                VehicleFocusCard(
                    focus: focus,
                    vehicle: viewModel.vehicles.first { $0.id == vehicleId },
                    onMore: onVehicle,
                    onClose: { withAnimation { viewModel.clearStopFocus() } }
                )
                .padding(.top, 8)
                .padding(.horizontal, 16)
            } else if !isStopOpen, let focus = viewModel.stopFocus {
                StopFocusBanner(
                    focus: focus,
                    vehicleCount: viewModel.stopFocusVehicles.count,
                    onClear: { withAnimation { viewModel.clearStopFocus() } }
                )
                .padding(.top, 8)
                .padding(.horizontal, 16)
                .transition(.move(edge: .top).combined(with: .opacity))
            }

            Spacer()
                .allowsHitTesting(false)

            HStack(alignment: .bottom) {
                // Messages d'état en bas à gauche (flux vide, données figées, sources en erreur)
                statusCapsules

                Spacer()
                    .allowsHitTesting(false)

                // Boutons en bas à droite, tous dans les deux mêmes couleurs
                VStack(spacing: 10) {
                    MapGlassButton(name: "Filtres", systemImage: "line.3.horizontal.decrease", active: viewModel.hasActiveFilters, action: onFilters)

                    LocateButton(show: onLocate)
                }
                .padding(.trailing, 24)
                .padding(.bottom, 24)
            }
        }
    }

    private var statusCapsules: some View {
        VStack(alignment: .leading, spacing: 8) {
            // Flux vide alors que tout fonctionne : TCL ne transmet rien.
            if viewModel.lastUpdate != nil, viewModel.error == nil, viewModel.vehicles.isEmpty {
                statusCapsule(
                    icon: "antenna.radiowaves.left.and.right.slash",
                    text: "TCL ne transmet aucune position en ce moment"
                )
            }

            // Données figées : le stream tourne mais plus aucune mise à jour n'aboutit.
            if viewModel.isLive, let lastUpdate = viewModel.lastUpdate {
                TimelineView(.periodic(from: .now, by: 5)) { _ in
                    let frozen = Date().timeIntervalSince(lastUpdate)
                    if frozen > 60 {
                        statusCapsule(
                            icon: "clock.arrow.circlepath",
                            text: "Dernières données reçues il y a \(Vehicle.formattedAge(frozen))"
                        )
                    }
                }
            }

            // Warning indicator si erreurs de données
            if !errors.isEmpty {
                Button(action: onErrors) {
                    HStack(spacing: 6) {
                        Image(systemName: "exclamationmark.triangle.fill")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(Color.appWarning)

                        Text(DataOutage.companion.badge(errors: errors))
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(.primary)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(.thinMaterial)
                    .clipShape(Capsule())
                    .shadow(color: .appWarning.opacity(0.2), radius: 4, x: 0, y: 2)
                    .overlay(
                        Capsule()
                            .strokeBorder(Color.appWarning.opacity(0.4), lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
            }

            LinesCapsule(nowEpoch: cutsNow, action: onLines)
        }
        .padding(.leading, 24)
        .padding(.bottom, 24)
    }

    /// Capsule d'information sobre, en bas à gauche de la carte.
    private func statusCapsule(icon: String, text: String) -> some View {
        HStack(spacing: 6) {
            Image(systemName: icon)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(Color.appWarning)
            Text(text)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(.primary)
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .background(.thinMaterial)
        .clipShape(Capsule())
        .shadow(color: .black.opacity(0.12), radius: 4, x: 0, y: 2)
    }

    /// Ce qui empêche les positions ou les alertes d'arriver.
    private var errors: [String] {
        [viewModel.error, alertViewModel.error].compactMap { $0 }
    }
}

// MARK: - Bandeau du véhicule touché

/// Remplace le bandeau trafic quand un véhicule a été touché : son dessin, la ligne et sa destination, puis
/// une phrase (l'arrêt que TCL donne, ponctualité) ; l'âge de la position ne
/// s'affiche que lorsqu'elle date. « Voir plus » pour la fiche, une croix pour retirer le filtre.
private struct VehicleFocusCard: View {
    let focus: StopLineFocus
    let vehicle: Vehicle?
    let onMore: (Vehicle) -> Void
    let onClose: () -> Void

    private var lineColor: Color { LineColorHelper.backgroundColor(for: focus.line) }
    /// Vide tant qu'elle est inconnue.
    private var destination: String { vehicle?.destination ?? focus.destination }

    var body: some View {
        HStack(spacing: 12) {
            VStack(spacing: 3) {
                if let model = focus.vehicleModel {
                    VehicleIllustration(model: model, place: .banner)
                }
                LineBadge(line: focus.line, size: 12)
            }
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .center, spacing: 10) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(focus.bannerTitle)
                            .font(.system(size: 15, weight: .bold))
                        if !destination.isEmpty {
                            Text("→ \(destination)")
                                .font(.system(size: 12))
                                .foregroundStyle(.secondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer(minLength: 0)
                    if let vehicle {
                        Button("Voir plus") { onMore(vehicle) }
                            .font(.system(size: 12, weight: .semibold))
                            .buttonStyle(.borderedProminent)
                            .buttonBorderShape(.capsule)
                            .controlSize(.small)
                            .tint(lineColor)
                            .foregroundStyle(LineColorHelper.textColor(for: focus.line))
                    }
                    Button(action: onClose) {
                        Image(systemName: "xmark")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundStyle(.secondary)
                            .frame(width: 28, height: 28)
                            .background(Color(.tertiarySystemFill), in: Circle())
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("Fermer")
                }

                if let vehicle {
                    TimelineView(.periodic(from: .now, by: 1)) { context in
                        VehicleStatusLines(
                            lead: vehicle.knownStop?.line,
                            vehicle: vehicle.shared,
                            nowMs: Int64(context.date.timeIntervalSince1970 * 1000)
                        )
                    }
                } else {
                    Text("Véhicule plus suivi pour l'instant")
                        .font(.system(size: 12))
                        .foregroundStyle(.secondary)
                }
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        // Un fond, pas un découpage : les perches d'un trolleybus dépassent du bandeau.
        .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .strokeBorder(lineColor.opacity(0.35), lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.12), radius: 8, x: 0, y: 3)
    }
}

// MARK: - Bandeau « bus de cet arrêt »

/// Les filtres masquent tous les véhicules : une phrase et « Tout afficher ».
private struct FiltersHideAllBanner: View {
    let onClear: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            Image(systemName: "line.3.horizontal.decrease.circle.fill")
                .font(.system(size: 22))
                .foregroundStyle(Color.appWarning)
            Text(MapFilterTexts.shared.HIDING_EVERYTHING)
                .font(.system(size: 13, weight: .semibold))
                .lineLimit(2)
            Spacer(minLength: 4)
            Button("Tout afficher", action: onClear)
                .font(.system(size: 12, weight: .semibold))
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
        }
        .mapBanner(edge: Color.appWarning.opacity(0.35))
    }
}

private struct StopFocusBanner: View {
    let focus: StopLineFocus
    let vehicleCount: Int
    let onClear: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            LineBadge(line: focus.line, size: 12)
            VStack(alignment: .leading, spacing: 2) {
                Text(focus.bannerTitle)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(1)
                Text(focus.bannerSubtitle(vehicleCount: Int32(vehicleCount)))
                    .font(.system(size: 11))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 4)
            Button("Tout afficher", action: onClear)
                .font(.system(size: 12, weight: .semibold))
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
        }
        .mapBanner()
    }
}

/// Bandeau de l'aperçu d'une coupure annoncée : quand elle aura lieu, et le retour à la carte en direct.
private struct CutPreviewBanner: View {
    let cut: NetworkCut
    let title: String
    let onClose: () -> Void

    var body: some View {
        HStack(spacing: 10) {
            LineBadge(line: cut.ligne, size: 12)
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.system(size: 13, weight: .semibold))
                    .lineLimit(2)
                Text("Coupure annoncée par TCL, sans les véhicules")
                    .font(.system(size: 11))
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 4)
            Button("Revenir au direct", action: onClose)
                .font(.system(size: 12, weight: .semibold))
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .controlSize(.small)
        }
        .mapBanner()
    }
}

private extension View {
    /// Habillage des bandeaux posés en haut de la carte.
    func mapBanner(edge: Color = Color.appAccent.opacity(0.25)) -> some View {
        self
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(.regularMaterial)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .strokeBorder(edge, lineWidth: 1)
            )
            .shadow(color: .black.opacity(0.12), radius: 8, x: 0, y: 3)
    }
}
