import SwiftUI
import Shared
import MapKit
import Combine

// MARK: - LiveMapRepresentable
//
// Remplace `Map { Annotation(coordinate:) { View } }` par un `MKMapView` UIKit.
//
// Motivation : chaque `Annotation` SwiftUI crée un `UIHostingView` + son sous-graphe
// `AttributeGraph`. Avec 300+ véhicules, `beginTransaction` doit traverser tous
// ces sous-graphes à chaque tick d'horloge (~27 % du CPU, O(N) par tick).
// Un `MKAnnotationView` avec `image: UIImage` n'a ni graphe ni transaction.
//
// Responsabilités :
//   1. Diff minimal des annotations à chaque `updateUIView` (pas de retrait global).
//   2. Animation : s'abonne à `AnimationClock.time` et met à jour seulement
//      `VehicleAnnotation.coordinate` + `transform` de la flèche (≈ 10 Hz).
//   3. Bridge bidirectionnel de la région caméra (avec garde anti-boucle).
//   4. Rendu des polylignes via `MKPolylineRenderer` (1 overlay par ligne).

struct LiveMapRepresentable: UIViewRepresentable {
    @ObservedObject var viewModel: LiveVehiclesViewModel
    @ObservedObject var stopsViewModel: TransitStopViewModel
    @ObservedObject var locationService: LocationService

    @Binding var region: MKCoordinateRegion
    /// Toucher un véhicule : la carte se filtre sur sa ligne (la fiche s'ouvre depuis le bandeau).
    let onVehicleTap: (Vehicle) -> Void
    @Binding var selectedMergedStop: MergedStop?
    @Binding var isSatellite: Bool
    /// Coupures du réseau, relues à l'instant [cutsNow] (secondes, avancé chaque minute par la vue).
    let networkCuts: NetworkCutsFile?
    let cutsNow: Int64
    /// Aperçu d'une coupure annoncée : seule elle est dessinée, coupée, et les véhicules s'effacent.
    let cutPreview: NetworkCut?
    /// Toucher un repère de coupure : la fiche de la ligne, ou la liste des lignes d'un repère groupé.
    let onCutMarkerTap: (NetworkCuts.CutMarker) -> Void
    /// Faux quand un autre onglet est affiché ou l'application en arrière-plan : la carte reste en mémoire mais n'anime
    /// plus ses véhicules, qui ne bougeaient que pour une carte cachée en prenant le fil principal dix fois par seconde.
    let isShown: Bool
    /// Vrai tant que l'accueil cache la carte : elle se cadre d'un coup, pour être en place quand il la découvre.
    let isCovered: Bool

    // MARK: - Lifecycle

    func makeUIView(context: Context) -> MKMapView {
        let mapView = MKMapView(frame: .zero)
        mapView.delegate = context.coordinator
        mapView.showsUserLocation = true
        mapView.showsCompass = false
        mapView.showsScale = false
        mapView.pointOfInterestFilter = .excludingAll

        // Ne pas laisser UIKit ajuster les insets de la MKMapView en fonction
        // de la safe area du UIHostingController parent (tab bar, status bar).
        // Sans ça, la map peut apparaître réduite ou décalée sur les iPhones.
        mapView.insetsLayoutMarginsFromSafeArea = false

        mapView.register(VehicleAnnotationView.self,   forAnnotationViewWithReuseIdentifier: VehicleAnnotationView.identifier)
        mapView.register(MergedStopAnnotationView.self, forAnnotationViewWithReuseIdentifier: MergedStopAnnotationView.identifier)
        mapView.register(CutMarkerAnnotationView.self, forAnnotationViewWithReuseIdentifier: CutMarkerAnnotationView.identifier)

        applyMapStyle(to: mapView, satellite: isSatellite)

        context.coordinator.mapView = mapView
        context.coordinator.setInitialRegion(region)
        context.coordinator.startClockSubscription()

        return mapView
    }

    func updateUIView(_ mapView: MKMapView, context: Context) {
        let coord = context.coordinator
        coord.setAnimating(isShown)

        // Véhicule sélectionné : halo et premier plan sur son marqueur.
        let focusedVehicleId = viewModel.stopFocus?.vehicleId
        if coord.focusedVehicleId != focusedVehicleId {
            coord.focusedVehicleId = focusedVehicleId
            coord.refreshHighlight()
        }

        // Style (plan / satellite)
        if coord.lastAppliedSatellite != isSatellite {
            applyMapStyle(to: mapView, satellite: isSatellite)
            coord.lastAppliedSatellite = isSatellite
        }

        // Région caméra (sens SwiftUI → MapKit).
        //
        // On ne pousse vers MapKit QUE si la valeur du binding a vraiment changé
        // depuis la dernière fois qu'on l'a poussée nous-mêmes (ex: bouton localisation).
        // Sinon `updateUIView` déclenché par un changement ViewModel écrase le pan
        // en cours de l'utilisateur → rebond visuel.
        if let last = coord.lastSetRegion {
            if !region.isApproximatelyEqual(to: last) {
                coord.lastSetRegion = region
                coord.isProgrammaticUpdate = true
                mapView.setRegion(region, animated: !isCovered)
            }
        } else {
            // Première updateUIView après makeUIView : setInitialRegion a déjà été
            // appelé, on enregistre juste la valeur courante.
            coord.lastSetRegion = region
        }

        // Nouvelle palette de couleurs : images et tracés sont reconstruits avec les nouvelles couleurs.
        if coord.lastPaletteVersion != viewModel.paletteVersion {
            coord.lastPaletteVersion = viewModel.paletteVersion
            coord.refreshLineColors()
        }

        // Diff des annotations et overlays
        coord.syncVehicleAnnotations(cutPreview == nil ? viewModel.displayVehicles : [], animated: viewModel.animatedVehicles)
        coord.updateCuts(file: networkCuts, now: cutsNow, preview: cutPreview)
        coord.syncMergedStopAnnotations(stopsViewModel.visibleMergedStops)
        // Filtre actif : seul le tracé de la ligne filtrée reste visible, quels que soient les réglages.
        if let focus = viewModel.stopFocus {
            coord.syncPolylineOverlays(
                busLines:     viewModel.busLines.filter { focus.isLine(name: $0.name) },
                transitLines: viewModel.transitLines.filter { focus.isLine(name: $0.name) }
            )
        } else {
            let visibleTransitLines = viewModel.transitLines.filter { line in
                let isTram = line.familyTransport.localizedCaseInsensitiveContains("tram")
                return isTram ? viewModel.showTramTraces : viewModel.showMetroTraces
            }
            coord.syncPolylineOverlays(
                busLines:     viewModel.showBusTraces ? viewModel.busLines : [],
                transitLines: visibleTransitLines
            )
        }

        coord.syncCutOverlays()
    }

    /// Force `UIViewRepresentable` à utiliser toute la taille proposée par SwiftUI,
    /// exactement comme SwiftUI `Map`. Sans ça, `MKMapView.intrinsicContentSize`
    /// peut prendre le dessus et produire une hauteur incorrecte dans un ZStack.
    func sizeThatFits(_ proposal: ProposedViewSize, uiView: MKMapView, context: Context) -> CGSize? {
        CGSize(
            width:  proposal.width  ?? UIScreen.main.bounds.width,
            height: proposal.height ?? UIScreen.main.bounds.height
        )
    }

    static func dismantleUIView(_ uiView: MKMapView, coordinator: Coordinator) {
        coordinator.tearDown()
    }

    // MARK: - Coordinator

    func makeCoordinator() -> Coordinator { Coordinator(owner: self) }

    final class Coordinator: NSObject, MKMapViewDelegate {
        let owner: LiveMapRepresentable
        /// Identifiant du véhicule sélectionné (filtre de ligne lancé depuis la carte).
        var focusedVehicleId: String?

        /// Applique ou retire le halo sur les marqueurs déjà rendus.
        func refreshHighlight() {
            guard let mapView else { return }
            for annotation in mapView.annotations {
                guard let vehicle = annotation as? VehicleAnnotation,
                      let view = vehicle.annotationView as? VehicleAnnotationView else { continue }
                view.isFocusedVehicle = vehicle.vehicle.id == focusedVehicleId
            }
        }
        weak var mapView: MKMapView?

        // Diff state
        private var vehicleAnnotations:   [String: VehicleAnnotation]    = [:]
        private var stopAnnotations:      [String: MergedStopAnnotation] = [:]
        private var busOverlaysById:      [String: MKPolyline]           = [:]
        private var transitOverlaysById:  [String: MKPolyline]           = [:]
        private var overlayColors:        [ObjectIdentifier: (UIColor, CGFloat)] = [:]

        // Coupures du réseau
        private let cutsLayer = NetworkCutsMapLayer()
        private var mapCuts: [NetworkCuts.MapCut] = []
        private var cutsState: (file: NetworkCutsFile?, now: Int64, preview: NetworkCut?)?
        /// Coupures affichées avec leurs tracés, recalculées quand l'ensemble affiché change.
        private var placedCuts: [NetworkCuts.PlacedCut] = []
        private var placedKey = ""
        /// Ensemble et région des derniers repères posés : rien à refaire tant qu'ils ne changent pas.
        private var markersState: (key: String, region: MKCoordinateRegion)?
        /// Marque de chaque arrêt (ligne qui ne passe plus), calculée à la demande pour les arrêts affichés.
        private var stopMarks: [String: NetworkCuts.StopMark] = [:]

        // Animation (horloge partagée avec le ViewModel)
        private let clock = AnimationClock()
        private var clockCancellable: AnyCancellable?
        private let miniatures = MiniatureStore()
        private var currentZoomLevel: Double = 12

        // Bridge région
        /// Dernière région que SwiftUI nous a demandé de pousser vers MapKit
        /// (via setInitialRegion ou un changement explicite du binding, ex. bouton localisation).
        /// Sert à distinguer "le binding a vraiment changé depuis SwiftUI" de
        /// "updateUIView s'est re-déclenché sur un changement ViewModel alors que
        /// la carte était au milieu d'un pan utilisateur" — cas qui causait un rebond.
        var lastSetRegion: MKCoordinateRegion? = nil
        var isProgrammaticUpdate = false
        var lastAppliedSatellite: Bool = false
        var lastPaletteVersion = 0
        private var regionDebounce: DispatchWorkItem?

        init(owner: LiveMapRepresentable) { self.owner = owner }

        // MARK: Horloge d'animation

        func startClockSubscription() {
            clock.start()
            // `AnimationClock.time` est @Published ; on évite le bouncing SwiftUI
            // en travaillant impérativement ici.
            clockCancellable = clock.$time
                .receive(on: DispatchQueue.main)
                .sink { [weak self] time in
                    self?.applyAnimationTick(time)
                }
        }

        /// Arrête l'horloge d'animation pendant que la carte est cachée, la relance quand elle revient.
        func setAnimating(_ animating: Bool) {
            guard animating != clock.isRunning else { return }
            if animating {
                clock.start()
            } else {
                clock.stop()
                miniatures.rest()
            }
        }

        func tearDown() {
            clockCancellable?.cancel()
            clockCancellable = nil
            clock.stop()
            regionDebounce?.cancel()
        }

        private var lastExpirySweep: CFTimeInterval = 0

        /// Applique la position et le cap interpolés à chaque véhicule affiché. Appelé ~10 fois/s.
        private func applyAnimationTick(_ time: CFTimeInterval) {
            guard let viewpoint else { return }
            miniatures.tick(at: time, showsStreets: viewpoint.showsStreets)
            // Une fois par seconde : un véhicule dont la position vient de devenir obsolète
            // (règle partagée `Vehicle.hideAfterSeconds`) quitte la carte sans attendre le prochain fetch.
            if time - lastExpirySweep >= 1 {
                lastExpirySweep = time
                removeVehicleAnnotations(ids: vehicleAnnotations.filter { !$0.value.vehicle.isShownOnMap }.map(\.key))
            }
            let animated = owner.viewModel.animatedVehicles
            let places = vehicleAnnotations.compactMap { id, annotation in animated[id].map { (annotation, $0.place(at: time)) } }
            let move = { for (annotation, place) in places { annotation.coordinate = place.coordinate } }
            if viewpoint.showsStreets {
                // De si près, un véhicule avance de plusieurs points entre deux tops : il glisse de l'un à l'autre
                UIView.animate(withDuration: AnimationClock.interval, delay: 0, options: [.curveLinear, .allowUserInteraction], animations: move)
            } else {
                move()
            }
            // Un seul envoi à l'écran pour tous les véhicules : avec un envoi chacun, l'interface attendait à chaque fois
            CATransaction.begin()
            for (annotation, place) in places {
                annotation.bearing = place.bearing
                show(annotation, on: annotation.annotationView, from: viewpoint)
            }
            CATransaction.commit()
        }

        // MARK: Apparence des véhicules

        /// D'où l'on regarde la carte : ce dont dépend l'apparence de tous ses véhicules.
        private struct Viewpoint {
            let zoom: Double
            /// Le haut de l'écran, en degrés depuis le nord.
            let rotation: Double
            let light: StageLight
            let density: Double

            var showsStreets: Bool { zoom >= MapStyle.shared.ZOOM_MINIATURES }
        }

        private var viewpoint: Viewpoint? {
            guard let mapView else { return nil }
            let isDark = mapView.traitCollection.userInterfaceStyle == .dark && !lastAppliedSatellite
            return Viewpoint(
                zoom: mapView.zoomLevel, rotation: mapView.camera.heading,
                light: isDark ? .night : .day, density: Double(mapView.traitCollection.displayScale)
            )
        }

        private func show(_ annotation: VehicleAnnotation, on view: VehicleAnnotationView?, from viewpoint: Viewpoint) {
            guard let view else { return }
            let heading = annotation.bearing == 0 ? nil : annotation.bearing - viewpoint.rotation
            view.apply(vehicle: annotation.vehicle, heading: heading, look: look(of: annotation, heading: heading, from: viewpoint))
        }

        private func look(of annotation: VehicleAnnotation, heading: Double?, from viewpoint: Viewpoint) -> VehicleLook {
            guard viewpoint.zoom >= MapStyle.shared.ZOOM_VEHICLE_BODY else { return .dot }
            // Sans cap, on ne saurait pas comment tourner la miniature : le véhicule garde son marqueur
            guard viewpoint.showsStreets, let heading else {
                annotation.miniature = nil
                return .marker
            }
            let style = MapMiniature.shared
            let direction = style.direction(bearing: heading, shown: annotation.miniature.map { KotlinInt(int: $0.direction) })
            let side = style.side(zoom: viewpoint.zoom)
            let pixels = style.pixels(side: side, density: viewpoint.density)
            if let picture = miniatures.picture(of: annotation.model, direction: direction, light: viewpoint.light, pixels: pixels) {
                annotation.miniature = (picture, direction)
            }
            // En attendant la bonne image, il garde celle qu'il montre
            guard let (picture, shown) = annotation.miniature else { return .marker }
            return .miniature(picture, side: side, foot: style.foot(direction: shown))
        }

        // MARK: Couleurs de lignes

        /// Purge les images et tracés rendus avec l'ancienne palette : les véhicules se redessinent au prochain top de
        /// l'horloge, les tracés sont ré-ajoutés par le prochain `syncPolylineOverlays`.
        func refreshLineColors() {
            guard let mapView else { return }
            MarkerImageCache.clearAll()
            for annotation in vehicleAnnotations.values { annotation.annotationView?.invalidateLineColors() }
            let showBadges = currentZoomLevel >= MapStyle.shared.ZOOM_STOP_BADGES
            for annotation in stopAnnotations.values {
                (mapView.view(for: annotation) as? MergedStopAnnotationView)?.apply(stop: annotation.stop, showBadges: showBadges, mark: stopMark(annotation.stop))
            }
            let overlays = Array(busOverlaysById.values) + Array(transitOverlaysById.values)
            busOverlaysById.removeAll()
            transitOverlaysById.removeAll()
            overlayColors.removeAll()
            mapView.removeOverlays(overlays)
            cutsLayer.refreshMarkerColors(on: mapView)
        }

        // MARK: Diff annotations

        func syncVehicleAnnotations(_ vehicles: [Vehicle], animated: [String: AnimatedVehicle]) {
            guard let mapView else { return }

            let incomingIDs = Set(vehicles.map(\.id))
            let currentIDs  = Set(vehicleAnnotations.keys)

            removeVehicleAnnotations(ids: Array(currentIDs.subtracting(incomingIDs)))

            // Ajouts et mises à jour ; l'horloge fait le reste
            var toAdd: [VehicleAnnotation] = []
            for vehicle in vehicles {
                if let existing = vehicleAnnotations[vehicle.id] {
                    existing.vehicle = vehicle
                } else {
                    let place = animated[vehicle.id]?.place(at: clock.time) ?? (coordinate: vehicle.coordinate, bearing: vehicle.bearing)
                    let annotation = VehicleAnnotation(vehicle: vehicle, coordinate: place.coordinate, bearing: place.bearing)
                    vehicleAnnotations[vehicle.id] = annotation
                    toAdd.append(annotation)
                }
            }
            if !toAdd.isEmpty { mapView.addAnnotations(toAdd) }
        }

        /// Retire de la carte les marqueurs des véhicules indiqués.
        private func removeVehicleAnnotations(ids: [String]) {
            guard let mapView, !ids.isEmpty else { return }
            let toRemove = ids.compactMap { id -> VehicleAnnotation? in
                guard let a = vehicleAnnotations.removeValue(forKey: id) else { return nil }
                a.annotationView = nil
                return a
            }
            mapView.removeAnnotations(toRemove)
        }

        func syncMergedStopAnnotations(_ stops: [MergedStop]) {
            guard let mapView else { return }

            let incomingIDs = Set(stops.map(\.id))
            let currentIDs  = Set(stopAnnotations.keys)

            let toRemoveIDs = currentIDs.subtracting(incomingIDs)
            if !toRemoveIDs.isEmpty {
                let toRemove = toRemoveIDs.compactMap { stopAnnotations.removeValue(forKey: $0) }
                mapView.removeAnnotations(toRemove)
            }

            var toAdd: [MergedStopAnnotation] = []
            for stop in stops {
                if stopAnnotations[stop.id] == nil {
                    let annotation = MergedStopAnnotation(stop: stop)
                    stopAnnotations[stop.id] = annotation
                    toAdd.append(annotation)
                }
            }
            if !toAdd.isEmpty { mapView.addAnnotations(toAdd) }
        }

        // MARK: Coupures du réseau

        /// Nouvelle lecture des coupures, nouvelle minute ou aperçu : recalcule le dessin et les marques d'arrêts.
        func updateCuts(file: NetworkCutsFile?, now: Int64, preview: NetworkCut?) {
            if let state = cutsState, state.file === file, state.now == now, state.preview === preview { return }
            cutsState = (file, now, preview)
            mapCuts = preview.map { [NetworkCuts.shared.previewCut(cut: $0, nowEpoch: now)].compactMap { $0 } }
                ?? NetworkCuts.shared.mapCuts(file: file, nowEpoch: now)
            stopMarks.removeAll()
            guard let mapView else { return }
            let showBadges = currentZoomLevel >= MapStyle.shared.ZOOM_STOP_BADGES
            for annotation in stopAnnotations.values {
                (mapView.view(for: annotation) as? MergedStopAnnotationView)?.apply(stop: annotation.stop, showBadges: showBadges, mark: stopMark(annotation.stop))
            }
        }

        /// Pose les coupures visibles à ce zoom (les bus de loin seulement si on les a demandés) et leurs
        /// repères sur la partie affichée de la carte.
        func syncCutOverlays() {
            guard let mapView else { return }
            let vm = owner.viewModel
            let filtered = vm.selectedLines.union([vm.selectedLine].compactMap { $0 })
            let shown = cutsState?.preview != nil ? mapCuts : mapCuts.filter {
                NetworkCuts.shared.isShown(cut: $0, zoom: currentZoomLevel, busTracesShown: vm.showBusTraces, filteredLines: filtered)
            }
            // Les tracés des lignes arrivent parfois après les coupures : leur nombre fait partie de la clé.
            let key = shown.map { "\($0.cut.id)|\($0.style)|\($0.label)" }.joined(separator: ",")
                + "|\(vm.transitLines.count)|\(vm.busLines.count)"
            if key != placedKey {
                placedKey = key
                placedCuts = shown.map { NetworkCuts.PlacedCut(mapCut: $0, lineTraces: $0.needsLineTraces ? lineTraces($0.line) : []) }
                cutsLayer.syncTraces(placedCuts, on: mapView)
            }
            guard mapView.bounds.width > 0 else { return }
            if let state = markersState, state.key == key, state.region.isApproximatelyEqual(to: mapView.region) { return }
            markersState = (key, mapView.region)
            cutsLayer.syncMarkers(placedCuts, on: mapView)
        }

        /// Tracé de la ligne [line], pour une ligne entière coupée que le fichier ne dessine pas, ou les repères d'une alerte non placée.
        private func lineTraces(_ line: String) -> [[LatLng]] {
            LiveVehiclesViewModel.traces(of: line, busLines: owner.viewModel.busLines, transitLines: owner.viewModel.transitLines)
        }

        /// Marque d'un arrêt : aucune pendant un aperçu, qui montre un autre moment que maintenant.
        private func stopMark(_ stop: MergedStop) -> NetworkCuts.StopMark {
            guard let state = cutsState, state.preview == nil, let file = state.file else { return .none }
            if let mark = stopMarks[stop.id] { return mark }
            let mark = NetworkCuts.shared.stopMark(cuts: stop.networkCuts(in: file, nowEpoch: state.now), lines: stop.allLines)
            stopMarks[stop.id] = mark
            return mark
        }

        // MARK: Diff overlays (polylignes)

        func syncPolylineOverlays(busLines: [BusLine], transitLines: [TransitLine]) {
            guard let mapView else { return }

            syncOverlayGroup(
                incoming:  busLines,
                idKey:     { $0.id },
                coordsKey: { $0.clLocationCoordinates },
                colorKey:  { (UIColor($0.lineColor), $0.lineWidth) },
                cache:     &busOverlaysById,
                mapView:   mapView
            )
            syncOverlayGroup(
                incoming:  transitLines,
                idKey:     { $0.id },
                coordsKey: { $0.clLocationCoordinates },
                colorKey:  { (UIColor($0.lineColor), $0.lineWidth) },
                cache:     &transitOverlaysById,
                mapView:   mapView
            )
        }

        private func syncOverlayGroup<Line>(
            incoming: [Line],
            idKey: (Line) -> String,
            coordsKey: (Line) -> [CLLocationCoordinate2D],
            colorKey: (Line) -> (UIColor, CGFloat),
            cache: inout [String: MKPolyline],
            mapView: MKMapView
        ) {
            let incomingIDs = Set(incoming.map(idKey))
            let currentIDs  = Set(cache.keys)

            // Retraits
            let toRemoveIDs = currentIDs.subtracting(incomingIDs)
            for id in toRemoveIDs {
                if let poly = cache.removeValue(forKey: id) {
                    overlayColors.removeValue(forKey: ObjectIdentifier(poly))
                    mapView.removeOverlay(poly)
                }
            }

            // Ajouts (les lignes ne changent que lors d'un refetch rare → pas d'update en place)
            var toAdd: [MKPolyline] = []
            for line in incoming {
                let id = idKey(line)
                if cache[id] != nil { continue }
                var coords = coordsKey(line)
                guard coords.count >= 2 else { continue }
                let poly = MKPolyline(coordinates: &coords, count: coords.count)
                cache[id] = poly
                overlayColors[ObjectIdentifier(poly)] = colorKey(line)
                toAdd.append(poly)
            }
            if !toAdd.isEmpty {
                // Les polylignes doivent être sous les annotations : MapKit les
                // empile dans l'ordre d'ajout, donc ajouter .belowLabels.
                mapView.addOverlays(toAdd, level: .aboveRoads)
            }
        }

        // MARK: Re-apply après changement de zoom

        private func refreshMarkers(for zoom: Double) {
            let prevZoom = currentZoomLevel
            currentZoomLevel = zoom
            guard let mapView else { return }

            syncCutOverlays()

            // Badges de ligne sur les arrêts.
            let prevBadges = prevZoom >= MapStyle.shared.ZOOM_STOP_BADGES
            let nextBadges = zoom     >= MapStyle.shared.ZOOM_STOP_BADGES
            if prevBadges != nextBadges {
                for annotation in stopAnnotations.values {
                    if let view = mapView.view(for: annotation) as? MergedStopAnnotationView {
                        view.apply(stop: annotation.stop, showBadges: nextBadges, mark: stopMark(annotation.stop))
                    }
                }
            }
        }

        // MARK: Région initiale

        func setInitialRegion(_ region: MKCoordinateRegion) {
            lastSetRegion = region
            isProgrammaticUpdate = true
            mapView?.setRegion(region, animated: false)
        }

        // MARK: MKMapViewDelegate

        func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            if annotation is MKUserLocation { return nil }

            switch annotation {
            case let vehicle as VehicleAnnotation:
                let view = mapView.dequeueReusableAnnotationView(
                    withIdentifier: VehicleAnnotationView.identifier,
                    for: vehicle
                ) as? VehicleAnnotationView ?? VehicleAnnotationView(annotation: vehicle, reuseIdentifier: VehicleAnnotationView.identifier)
                view.annotation = vehicle
                view.isFocusedVehicle = vehicle.vehicle.id == focusedVehicleId
                if let viewpoint { show(vehicle, on: view, from: viewpoint) }
                vehicle.annotationView = view
                return view

            case let stop as MergedStopAnnotation:
                let view = mapView.dequeueReusableAnnotationView(
                    withIdentifier: MergedStopAnnotationView.identifier,
                    for: stop
                ) as? MergedStopAnnotationView ?? MergedStopAnnotationView(annotation: stop, reuseIdentifier: MergedStopAnnotationView.identifier)
                view.annotation = stop
                view.apply(stop: stop.stop, showBadges: currentZoomLevel >= MapStyle.shared.ZOOM_STOP_BADGES, mark: stopMark(stop.stop))
                return view

            case let cut as CutMarkerAnnotation:
                let view = mapView.dequeueReusableAnnotationView(
                    withIdentifier: CutMarkerAnnotationView.identifier,
                    for: cut
                ) as? CutMarkerAnnotationView ?? CutMarkerAnnotationView(annotation: cut, reuseIdentifier: CutMarkerAnnotationView.identifier)
                view.annotation = cut
                view.apply(cut.marker)
                return view

            default:
                return nil
            }
        }

        func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            if let cut = overlay as? CutPolyline { return cutsLayer.renderer(for: cut) }
            guard let poly = overlay as? MKPolyline else { return MKOverlayRenderer(overlay: overlay) }
            let renderer = MKPolylineRenderer(polyline: poly)
            if let (color, width) = overlayColors[ObjectIdentifier(poly)] {
                renderer.strokeColor = color
                renderer.lineWidth = width
            } else {
                renderer.strokeColor = UIColor(Color(hex: AppColors.shared.routeUnknown))
                renderer.lineWidth = 3
            }
            renderer.lineCap = .round
            renderer.lineJoin = .round
            renderer.alpha = CGFloat(MapStyle.shared.routeOpacity)
            return renderer
        }

        func mapView(_ mapView: MKMapView, didSelect annotation: MKAnnotation) {
            switch annotation {
            case let v as VehicleAnnotation:
                owner.onVehicleTap(v.vehicle)
            case let s as MergedStopAnnotation:
                owner.selectedMergedStop = s.stop
            case let c as CutMarkerAnnotation:
                owner.onCutMarkerTap(c.marker)
            default:
                break
            }
            mapView.deselectAnnotation(annotation, animated: false)
        }

        func mapView(_ mapView: MKMapView, regionWillChangeAnimated animated: Bool) {
            // Marqué comme programmatique si on vient de pousser setRegion.
            // Pas besoin de tracker isUserInteracting — on utilise lastSetRegion.
        }

        func mapView(_ mapView: MKMapView, regionDidChangeAnimated animated: Bool) {
            isProgrammaticUpdate = false

            // Remonte la région au ViewModel (viewport filter).
            let zoom = mapView.zoomLevel
            owner.viewModel.showsStreets = zoom >= MapStyle.shared.ZOOM_MINIATURES
            owner.viewModel.updateVisibleRegion(mapView.region)
            owner.stopsViewModel.updateVisibleStops(zoom: zoom, region: mapView.region)
            refreshMarkers(for: zoom)

            // Remonte vers le binding SwiftUI uniquement si le mouvement vient
            // de l'utilisateur (pas de notre setRegion programmatique).
            // On met à jour `lastSetRegion` EN PREMIER pour que le prochain
            // updateUIView (déclenché par `owner.region =`) ne refasse pas setRegion.
            regionDebounce?.cancel()
            let item = DispatchWorkItem { [weak self, weak mapView] in
                guard let self, let mapView else { return }
                let current = mapView.region
                self.lastSetRegion = current   // garde AVANT la mise à jour du binding
                self.owner.region  = current
            }
            regionDebounce = item
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.15, execute: item)
        }

        // MARK: Constants

    }

    // MARK: - Style

    private func applyMapStyle(to mapView: MKMapView, satellite: Bool) {
        if satellite {
            mapView.preferredConfiguration = MKImageryMapConfiguration(elevationStyle: .realistic)
        } else {
            let config = MKStandardMapConfiguration(elevationStyle: .flat, emphasisStyle: .default)
            config.pointOfInterestFilter = .excludingAll
            mapView.preferredConfiguration = config
        }
    }
}

private extension MKMapView {
    /// Niveau de zoom (grille partagée `MapStyle`), le même que la carte soit tournée ou non.
    var zoomLevel: Double {
        let left = MKMapPoint(convert(CGPoint(x: bounds.minX, y: bounds.midY), toCoordinateFrom: self))
        let right = MKMapPoint(convert(CGPoint(x: bounds.maxX, y: bounds.midY), toCoordinateFrom: self))
        let degrees = 360 * hypot(right.x - left.x, right.y - left.y) / MKMapSize.world.width
        return MapStyle.shared.zoomLevel(longitudeDelta: degrees, widthPoints: Double(bounds.width))
    }
}

// MARK: - MKCoordinateRegion comparaison tolérante

private extension MKCoordinateRegion {
    func isApproximatelyEqual(to other: MKCoordinateRegion, tolerance: Double = 1e-6) -> Bool {
        abs(center.latitude  - other.center.latitude)   < tolerance &&
        abs(center.longitude - other.center.longitude)  < tolerance &&
        abs(span.latitudeDelta  - other.span.latitudeDelta)  < tolerance &&
        abs(span.longitudeDelta - other.span.longitudeDelta) < tolerance
    }
}
