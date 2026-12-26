import SwiftUI
import MapKit
import CoreLocation

struct TravauxMapView: View {
    /// Lien vers un chantier (widget) : sa fiche s'ouvre dès que les chantiers sont chargés.
    @Binding var link: WidgetLink?
    @StateObject private var viewModel = TravauxViewModel()
    @ObservedObject private var locationService = LocationService.shared
    @State private var selectedTravaux: Travaux?
    @State private var pendingWorkId: String?
    @State private var showFilters = false
    @State private var move = MapMove.to(CLLocationCoordinate2D(latitude: 45.764043, longitude: 4.835659), span: 0.08, isAnimated: false)
    @State private var hasSetInitialLocation = false
    @State private var isSatellite = false

    var body: some View {
        ZStack {
            map
            if viewModel.isLoading && viewModel.travaux.isEmpty {
                loadingOverlay
            }
            if let error = viewModel.error, viewModel.travaux.isEmpty {
                ServerErrorOverlay(error: error) {
                    Task { await viewModel.loadTravaux() }
                }
            }
            MapBottomFade()
            overlayControls
        }
        .sheet(item: $selectedTravaux) { travaux in
            TravauxDetailSheet(travaux: travaux)
                .presentationDetents([.medium, .large])
                .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showFilters) {
            TravauxFiltersSheet(viewModel: viewModel)
                .presentationDetents([.medium])
                .presentationDragIndicator(.visible)
        }
        .onAppear {
            consumeLink()
            viewModel.onAppear()
        }
        .onChange(of: link) { _, _ in
            consumeLink()
            resolvePendingWork()
        }
        .onChange(of: viewModel.travaux) { _, _ in resolvePendingWork() }
        .withInitialLocation(move: $move, hasSetInitialLocation: $hasSetInitialLocation)
    }

    /// Un lien sans chantier ouvre seulement la carte ; avec un chantier, sa fiche suit dès les données.
    private func consumeLink() {
        guard case .works(let id) = link else { return }
        pendingWorkId = id
        link = nil
    }

    private func resolvePendingWork() {
        guard let id = pendingWorkId, let travaux = viewModel.travaux.first(where: { $0.id == id }) else { return }
        pendingWorkId = nil
        hasSetInitialLocation = true
        move = .to(travaux.centroid, span: 0.006)
        Task {
            try? await Task.sleep(for: .milliseconds(500))
            await MainActor.run { selectedTravaux = travaux }
        }
    }
    
    private var map: some View {
        PlacesMap(move: move, places: places, shapes: viewModel.areas.flatMap(\.shapes), isSatellite: isSatellite) { viewModel.show($0) }
            .ignoresSafeArea()
    }

    /// Les groupes, que l'on touche pour s'en approcher, puis les chantiers.
    private var places: [MapPlace] {
        let clusters = viewModel.clusters.map { cluster in
            MapPlace(id: cluster.id, coordinate: cluster.coordinate, name: "\(cluster.count) chantiers") { _ in
                MarkerImageCache.cluster(count: cluster.count, tint: cluster.tint)
            } onTap: { move = .to(cluster.coordinate, span: 0.015) }
        }
        return clusters + viewModel.displayTravaux.map { travaux in
            MapPlace(id: travaux.id, coordinate: travaux.centroid, name: travaux.nomChantier) { _ in
                MarkerImageCache.worksDisc(travaux)
            } onTap: { selectedTravaux = travaux }
        }
    }

    private var loadingOverlay: some View {
        VStack(spacing: 16) {
            ProgressView()
                .scaleEffect(1.5)
            Text("Chargement des travaux...")
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .padding(24)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 24))
        .shadow(color: .black.opacity(0.12), radius: 12, x: 0, y: 4)
    }
    
    private var overlayControls: some View {
        VStack {
            // Le dégradé du haut, sous le bouton de retour et le titre.
            MapTopBar {}

            Spacer()
            
            HStack(alignment: .bottom) {
                Spacer()
                
                // Boutons à droite
                VStack(spacing: 10) {
                    MapGlassButton(systemImage: "globe.europe.africa", active: isSatellite) {
                        withAnimation { isSatellite.toggle() }
                    }

                    MapGlassButton(systemImage: "line.3.horizontal.decrease", active: viewModel.hasActiveFilters) {
                        showFilters = true
                    }

                    MapGlassButton(systemImage: "location.fill") {
                        if let userLocation = locationService.currentLocation {
                            move = .to(userLocation.coordinate, span: 0.01)
                        } else {
                            locationService.requestPermission()
                            locationService.startUpdatingLocation()
                        }
                    }
                }
                .padding(.trailing, 24)
                .padding(.bottom, 24)
            }
        }
    }
    
}

// MARK: - Emprise

private extension Travaux {
    /// L'emprise du chantier, à la couleur de son avancement.
    var shapes: [MapShape] {
        coordinates.indices.map { index in
            MapShape(id: "\(id) \(index) \(progressToken)", coordinates: { coordinates[index] }, color: progressColor, width: 2, fill: 0.3)
        }
    }
}

// MARK: - Travaux Detail Sheet

struct TravauxDetailSheet: View {
    let travaux: Travaux
    @Environment(\.dismiss) private var dismiss
    
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    // Graphe de progression circulaire
                    progressCircle
                    
                    // Type de travaux
                    typeCard
                    
                    // Adresse et localisation
                    locationCard
                    
                    // Responsable
                    responsableCard
                    
                    // Période et dates
                    periodCard
                    
                    // Description si disponible
                    if let description = travaux.description, !description.isEmpty {
                        descriptionCard
                    }
                    
                    // Bouton de navigation
                    navigationButton
                }
                .padding(20)
            }
            .background(.ultraThinMaterial)
            .navigationTitle("")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Fermer") {
                        dismiss()
                    }
                    .fontWeight(.semibold)
                }
            }
        }
    }
    
    // MARK: - Progress Circle
    
    private var progressCircle: some View {
        VStack(spacing: 16) {
            ZStack {
                // Background circle
                Circle()
                    .stroke(travaux.progressColor.opacity(0.2), lineWidth: 12)
                    .frame(width: 140, height: 140)
                
                // Progress circle
                Circle()
                    .trim(from: 0, to: travaux.completionPercentage / 100)
                    .stroke(
                        travaux.progressColor,
                        style: StrokeStyle(lineWidth: 12, lineCap: .round)
                    )
                    .frame(width: 140, height: 140)
                    .rotationEffect(.degrees(-90))
                    .animation(.spring(response: 0.6, dampingFraction: 0.8), value: travaux.completionPercentage)
                
                // Percentage text
                VStack(spacing: 4) {
                    Text("\(Int(travaux.completionPercentage))%")
                        .font(.system(size: 36, weight: .bold))
                        .foregroundStyle(travaux.progressColor)
                    
                    Text("Réalisé")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
            
            // Status badge
            HStack(spacing: 8) {
                Image(systemName: travaux.avancement.icon)
                    .font(.system(size: 14, weight: .semibold))
                Text(travaux.avancement.displayName)
                    .font(.subheadline)
                    .fontWeight(.semibold)
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)
            .background(travaux.progressColor)
            .clipShape(Capsule())
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 20)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 24))
        .shadow(color: .black.opacity(0.08), radius: 12, x: 0, y: 4)
    }
    
    // MARK: - Type Card
    
    private var typeCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Type de travaux", systemImage: "hammer.fill")
                .font(.headline)
                .foregroundStyle(.primary)
            
            HStack(spacing: 12) {
                Image(systemName: travaux.type.icon)
                    .font(.system(size: 24))
                    .foregroundStyle(travaux.progressColor)
                    .frame(width: 44, height: 44)
                    .background(travaux.progressColor.opacity(0.15))
                    .clipShape(Circle())
                
                VStack(alignment: .leading, spacing: 4) {
                    Text(travaux.type.rawValue)
                        .font(.subheadline)
                        .fontWeight(.semibold)
                    
                    Text(travaux.natureChantier.rawValue)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                
                Spacer()
            }
        }
        .padding(16)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
    
    // MARK: - Location Card
    
    private var locationCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Localisation", systemImage: "mappin.circle.fill")
                .font(.headline)
                .foregroundStyle(.primary)
            
            VStack(alignment: .leading, spacing: 8) {
                Text(travaux.nomChantier)
                    .font(.subheadline)
                    .fontWeight(.semibold)
                
                HStack(spacing: 6) {
                    Image(systemName: "location.fill")
                        .font(.caption)
                        .foregroundStyle(Color.appError)
                    Text(travaux.nom)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
                
                HStack(spacing: 6) {
                    Image(systemName: "building.2.fill")
                        .font(.caption)
                        .foregroundStyle(Color.appAccent)
                    Text(travaux.commune)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .padding(16)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
    
    // MARK: - Responsable Card
    
    private var responsableCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Responsable", systemImage: "person.circle.fill")
                .font(.headline)
                .foregroundStyle(.primary)
            
            HStack(spacing: 12) {
                Image(systemName: "building.columns.fill")
                    .font(.system(size: 20))
                    .foregroundStyle(Color.appAccent)
                    .frame(width: 40, height: 40)
                    .background(Color.appAccent.opacity(0.15))
                    .clipShape(Circle())
                
                Text(travaux.intervenant)
                    .font(.subheadline)
                    .fontWeight(.medium)
                
                Spacer()
            }
        }
        .padding(16)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
    
    // MARK: - Period Card
    
    private var periodCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Période des travaux", systemImage: "calendar")
                .font(.headline)
                .foregroundStyle(.primary)
            
            HStack(spacing: 16) {
                // Début
                VStack(alignment: .leading, spacing: 6) {
                    Text("Début")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .textCase(.uppercase)
                    
                    if let debut = travaux.debutChantier {
                        Text(debut.formatted(date: .abbreviated, time: .omitted))
                            .font(.subheadline)
                            .fontWeight(.semibold)
                    } else {
                        Text("Non spécifié")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                }
                
                Image(systemName: "arrow.right")
                    .foregroundStyle(.secondary)
                    .font(.caption)
                
                // Fin
                VStack(alignment: .leading, spacing: 6) {
                    Text("Fin prévue")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                        .textCase(.uppercase)
                    
                    if let fin = travaux.finChantier {
                        Text(fin.formatted(date: .abbreviated, time: .omitted))
                            .font(.subheadline)
                            .fontWeight(.semibold)
                    } else {
                        Text("Non spécifié")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                }
                
                Spacer()
            }
            
            // Jours restants
            if let remaining = travaux.remainingDays, remaining > 0 {
                Divider()
                
                HStack(spacing: 8) {
                    Image(systemName: "clock.fill")
                        .foregroundStyle(Color.appWarning)
                    Text("\(remaining) jours restants")
                        .font(.subheadline)
                        .fontWeight(.medium)
                        .foregroundStyle(Color.appWarning)
                }
            }
        }
        .padding(16)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
    
    // MARK: - Description Card
    
    private var descriptionCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            Label("Description", systemImage: "text.alignleft")
                .font(.headline)
                .foregroundStyle(.primary)
            
            Text(travaux.description ?? "")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(16)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
    
    private var headerSection: some View {
        VStack(spacing: 16) {
            // Badge type de chantier
            HStack(spacing: 8) {
                Image(systemName: travaux.natureChantier.icon)
                    .font(.system(size: 18, weight: .semibold))
                Text(travaux.natureChantier.rawValue)
                    .font(.subheadline)
                    .fontWeight(.semibold)
            }
            .foregroundStyle(.white)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(travaux.natureChantier.color)
            .clipShape(Capsule())
            
            // Nom du chantier (simplifié)
            Text(travaux.nomChantier)
                .font(.title3)
                .fontWeight(.bold)
                .multilineTextAlignment(.center)
                .lineLimit(3)
            
            // Adresse
            VStack(spacing: 4) {
                HStack(spacing: 6) {
                    Image(systemName: "mappin.circle.fill")
                        .foregroundStyle(Color.appError)
                    Text(travaux.nom)
                        .lineLimit(2)
                }
                .font(.subheadline)
                
                Text(travaux.commune)
                    .font(.caption)
                    .foregroundStyle(.secondary)
            }
            
            // Intervenant (si pertinent)
            if travaux.intervenant != "Non spécifié" && !travaux.intervenant.isEmpty {
                HStack(spacing: 6) {
                    Image(systemName: "person.circle.fill")
                        .foregroundStyle(Color.appAccent)
                    Text(travaux.intervenant)
                        .font(.caption)
                        .foregroundStyle(.secondary)
                }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(24)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 24))
        .shadow(color: .black.opacity(0.08), radius: 12, x: 0, y: 4)
    }
    
    private var datesCard: some View {
        VStack(alignment: .leading, spacing: 16) {
            Label("Période", systemImage: "calendar")
                .font(.headline)
                .foregroundStyle(Color.appAccent)
            
            HStack(spacing: 20) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("Début")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    if let debut = travaux.debutChantier {
                        Text(debut.formatted(date: .abbreviated, time: .omitted))
                            .font(.subheadline)
                            .fontWeight(.semibold)
                    } else {
                        Text("Non spécifié")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                }
                
                Image(systemName: "arrow.right")
                    .foregroundStyle(.secondary)
                
                VStack(alignment: .leading, spacing: 4) {
                    Text("Fin prévue")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    if let fin = travaux.finChantier {
                        Text(fin.formatted(date: .abbreviated, time: .omitted))
                            .font(.subheadline)
                            .fontWeight(.semibold)
                    } else {
                        Text("Non spécifié")
                            .font(.subheadline)
                            .foregroundStyle(.secondary)
                    }
                }
                
                Spacer()
            }
            
            // Jours restants
            if let remaining = travaux.remainingDays, remaining > 0 {
                HStack {
                    Image(systemName: "clock")
                        .foregroundStyle(Color.appWarning)
                    Text("\(remaining) jours restants")
                        .font(.subheadline)
                        .fontWeight(.medium)
                        .foregroundStyle(Color.appWarning)
                }
            }
            
            // Avancement
            HStack {
                Image(systemName: travaux.avancement.icon)
                    .foregroundStyle(travaux.avancement.color)
                Text(travaux.avancement.displayName)
                    .font(.subheadline)
                    .fontWeight(.medium)
                    .foregroundStyle(travaux.avancement.color)
            }
        }
        .padding(20)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
    
    private var perturbationCard: some View {
        VStack(alignment: .leading, spacing: 16) {
            Label("Impact sur la circulation", systemImage: "car.fill")
                .font(.headline)
                .foregroundStyle(Color.appWarning)
            
            HStack {
                Image(systemName: travaux.typeperturbation.icon)
                    .font(.system(size: 20))
                    .foregroundStyle(perturbationColor)
                    .frame(width: 32)
                
                VStack(alignment: .leading, spacing: 2) {
                    Text(travaux.typeperturbation.displayName)
                        .font(.subheadline)
                        .fontWeight(.semibold)
                }
                
                Spacer()
            }
            .padding(16)
            .background(perturbationColor.opacity(0.1))
            .clipShape(RoundedRectangle(cornerRadius: 12))
            
            if let description = travaux.description, !description.isEmpty {
                Text(description)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        }
        .padding(20)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 18))
        .shadow(color: .black.opacity(0.06), radius: 8, x: 0, y: 3)
    }
    
    private var localisationCard: some View {
        VStack(alignment: .leading, spacing: 16) {
            Label("Localisation", systemImage: "map.fill")
                .font(.headline)
                .foregroundStyle(Color.appSuccess)
            
            if let precision = travaux.precisionLocalisation, !precision.isEmpty {
                HStack(alignment: .top, spacing: 12) {
                    Image(systemName: "info.circle")
                        .foregroundStyle(.secondary)
                    Text(precision)
                        .font(.subheadline)
                }
            }
            
            HStack(spacing: 12) {
                Image(systemName: "person.fill")
                    .foregroundStyle(.secondary)
                VStack(alignment: .leading, spacing: 2) {
                    Text("Intervenant")
                        .font(.caption)
                        .foregroundStyle(.secondary)
                    Text(travaux.intervenant)
                        .font(.subheadline)
                }
            }
        }
        .padding(20)
        .background(.regularMaterial)
        .clipShape(RoundedRectangle(cornerRadius: 16))
    }
    
    private var navigationButton: some View {
        Button {
            openInMaps()
        } label: {
            HStack(spacing: 12) {
                Image(systemName: "location.fill.viewfinder")
                    .font(.system(size: 20, weight: .semibold))
                Text("S'y rendre")
                    .font(.headline)
                    .fontWeight(.semibold)
                Image(systemName: "arrow.right")
                    .font(.system(size: 16, weight: .bold))
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 18)
            .background(
                LinearGradient(
                    colors: [Color.appAccent, Color.appAccent.opacity(0.8)],
                    startPoint: .leading,
                    endPoint: .trailing
                )
            )
            .foregroundStyle(.white)
            .clipShape(RoundedRectangle(cornerRadius: 16))
            .shadow(color: .appAccent.opacity(0.3), radius: 8, x: 0, y: 4)
        }
        .buttonStyle(.plain)
    }
    
    private var perturbationColor: Color {
        switch travaux.typeperturbation {
        case .circulationInterdite: return .appError
        case .circulationReduite: return .appWarning
        case .circulationAlternee: return .appSuccess
        case .genePonctuelle: return .appAccent
        case .autre: return .appNeutral
        }
    }
    
    private func openInMaps() {
        let placemark = MKPlacemark(coordinate: travaux.centroid)
        let mapItem = MKMapItem(placemark: placemark)
        mapItem.name = travaux.nomChantier
        mapItem.openInMaps()
    }
}

// MARK: - Filters Sheet

struct TravauxFiltersSheet: View {
    @ObservedObject var viewModel: TravauxViewModel
    @Environment(\.dismiss) private var dismiss
    
    var body: some View {
        NavigationStack {
            List {
                Section {
                    TextField("Rechercher...", text: $viewModel.searchText)
                        .textFieldStyle(.plain)
                }
                
                Section("Type de chantier") {
                    ForEach(TravauxNatureChantier.allCases, id: \.self) { nature in
                        Button {
                            viewModel.toggleNatureChantier(nature)
                        } label: {
                            HStack {
                                Image(systemName: nature.icon)
                                    .foregroundStyle(nature.color)
                                    .frame(width: 28)
                                
                                Text(nature.rawValue)
                                    .foregroundStyle(.primary)
                                
                                Spacer()
                                
                                if viewModel.selectedNatureChantier.contains(nature) {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(Color.appAccent)
                                } else {
                                    Image(systemName: "circle")
                                        .foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
                
                Section {
                    HStack {
                        Text("Chantiers affichés")
                            .foregroundStyle(.secondary)
                        Spacer()
                        Text("\(viewModel.filteredTravaux.count)")
                            .fontWeight(.semibold)
                    }
                }
                
                Section {
                    Button("Réinitialiser les filtres") {
                        viewModel.resetFilters()
                    }
                    .foregroundStyle(Color.appError)
                }
            }
            .navigationTitle("Filtres")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Terminé") {
                        dismiss()
                    }
                    .fontWeight(.semibold)
                }
            }
        }
    }
}

// MARK: - Preview

#Preview {
    TravauxMapView(link: .constant(nil))
}
