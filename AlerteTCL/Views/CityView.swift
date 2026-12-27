import SwiftUI
import MapKit
import Shared

extension CityTile: Identifiable {
    public var id: String { name }
}

/// Onglet « Autour de moi » : un accueil à tuiles de verre posées sur une carte immobile (stationnement et
/// chantiers, avec leurs chiffres en direct), puis la carte de la tuile choisie, poussée dans la
/// navigation : bouton de retour système et geste de balayage. Les Vélo'v ont leur onglet.
struct CityView: View {
    /// Lien vers un parking ou un chantier : la carte concernée s'ouvre sans passer par l'accueil.
    @Binding var link: WidgetLink?
    @State private var selectedTile: CityTile?

    var body: some View {
        NavigationStack {
            CityChooserView { tile in selectedTile = tile }
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(item: $selectedTile) { tile in
                    content(for: tile)
                        .navigationTitle(tile.title)
                        .navigationBarTitleDisplayMode(.inline)
                }
        }
        .onAppear { open(link) }
        .onChange(of: link) { _, link in open(link) }
    }

    /// La tuile qui correspond au lien ; la carte ouverte consomme ensuite le lien avec ses données.
    private func open(_ link: WidgetLink?) {
        let wanted: CityTile?
        switch link {
        case .parking: wanted = .parkingCar
        case .works: wanted = .travaux
        default: wanted = nil
        }
        if let wanted, selectedTile != wanted { selectedTile = wanted }
    }

    @ViewBuilder
    private func content(for tile: CityTile) -> some View {
        if let type = tile.parkingType.flatMap(ParkingType.init(shared:)) {
            ParkingMapView(parkingType: type, link: $link)
        } else {
            TravauxMapView(link: $link)
        }
    }
}

// MARK: - Accueil

/// La carte de la ville, immobile, sous un voile ; les tuiles de verre par-dessus.
private struct CityChooserView: View {
    let onChoose: (CityTile) -> Void

    /// La tuile dont le film passe : un seul bouge à la fois.
    @State private var playing: CityTile = .parkingCar

    private let tiles: [CityTile] = CityTile.companion.all
    private var parkingTiles: [CityTile] { tiles.filter { $0.parkingType != nil } }
    private var otherTiles: [CityTile] { tiles.filter { $0.parkingType == nil } }

    var body: some View {
        ZStack {
            MapBackdrop()
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    Text("Autour de moi")
                        .font(.largeTitle.bold())
                        .padding(.bottom, 6)
                    // Les tuiles de stationnement deux par deux ; une tuile seule sur sa rangée s'étire.
                    ForEach(Array(stride(from: 0, to: parkingTiles.count, by: 2)), id: \.self) { index in
                        if index + 1 < parkingTiles.count {
                            HStack(spacing: 14) {
                                tileCard(parkingTiles[index], wide: false)
                                tileCard(parkingTiles[index + 1], wide: false)
                            }
                            .fixedSize(horizontal: false, vertical: true)
                        } else {
                            tileCard(parkingTiles[index], wide: true)
                        }
                    }
                    ForEach(otherTiles) { tile in
                        tileCard(tile, wide: true)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(20)
            }
        }
    }

    private func tileCard(_ tile: CityTile, wide: Bool) -> some View {
        CityTileCard(tile: tile, wide: wide, isPlaying: tile == playing, onEnd: { playing = tile.next }) { onChoose(tile) }
    }
}

/// La ville en fond, autour de notre position si elle est connue : une image, qui se refait quand on revient ici d'un autre quartier.
/// Une vraie carte garderait sa mémoire tant que l'application est ouverte.
private struct MapBackdrop: View {
    /// Ce qu'on demande au système : une autre image n'est prise que si cela change, jamais parce qu'on marche.
    private struct Shot: Equatable {
        let size: CGSize
        let isDark: Bool
        let isAroundUs: Bool
    }

    /// Suivie d'ici plutôt que de l'accueil : une nouvelle position ne redessine pas les tuiles.
    @ObservedObject private var locationService = LocationService.shared
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.displayScale) private var displayScale
    @State private var taken: (shot: Shot, center: LatLng, picture: UIImage)?

    var body: some View {
        ZStack {
            GeometryReader { screen in
                let shot = Shot(size: screen.size, isDark: colorScheme == .dark, isAroundUs: locationService.currentLocation != nil)
                ZStack {
                    if let picture = taken?.picture {
                        Image(uiImage: picture)
                            .id(ObjectIdentifier(picture))
                            .transition(.opacity)
                    }
                }
                .task(id: shot) { await take(shot) }
            }
            // Voile qui s'épaissit vers le bas pour garder les textes lisibles.
            Rectangle()
                .fill(.background)
                .mask(LinearGradient(stops: [
                    .init(color: .black.opacity(0.45), location: 0),
                    .init(color: .black.opacity(0.90), location: 1),
                ], startPoint: .top, endPoint: .bottom))
        }
        .ignoresSafeArea()
        .accessibilityHidden(true)
    }

    private func take(_ shot: Shot) async {
        let here = locationService.currentLocation?.coordinate.latLng
        if let taken, taken.shot == shot, MapOpening.companion.stillShows(center: taken.center, here: here) { return }
        let center = MapOpening.companion.pictureCenter(here: here)
        let width = 1500.0
        let region = MKCoordinateRegion(
            center: center.clCoordinate,
            latitudinalMeters: width * shot.size.height / max(shot.size.width, 1), longitudinalMeters: width
        )
        guard let snapshot = await CitySnapshot.take(
            region: region, size: shot.size, scale: displayScale, dark: shot.isDark, showsBuildings: true
        ) else { return }
        withAnimation(.easeOut(duration: 0.3)) { taken = (shot, center, snapshot.image) }
    }
}

/// Une tuile : la mascotte en situation (`Film`), et ce qu'on trouve derrière.
private struct CityTileCard: View {
    let tile: CityTile
    let wide: Bool
    let isPlaying: Bool
    let onEnd: () -> Void
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            Group {
                if wide {
                    HStack(spacing: 14) {
                        film
                        texts
                        Spacer(minLength: 0)
                    }
                } else {
                    VStack(alignment: .leading, spacing: 12) {
                        film.frame(maxWidth: .infinity)
                        texts
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                }
            }
            .padding(18)
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(RoundedRectangle(cornerRadius: 28))
        }
        .buttonStyle(.plain)
        .glassSurface(RoundedRectangle(cornerRadius: 28))
    }

    private var film: some View {
        FilmView(film: tile.film, isPlaying: isPlaying, onEnd: onEnd)
    }

    private var texts: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(tile.title)
                .font(.system(size: 17, weight: .bold))
                .foregroundStyle(.primary)
                .multilineTextAlignment(.leading)
            Text(tile.subtitle)
                .font(.system(size: 13))
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.leading)
        }
    }
}
