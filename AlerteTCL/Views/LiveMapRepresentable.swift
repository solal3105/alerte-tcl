import SwiftUI
import Shared
import MapKit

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
//   2. Animation : à chaque top de l'`AnimationClock` (≈ 10 Hz), ne touche que les véhicules qui
//      avancent (`VehicleAnnotation.coordinate` + `transform` de la flèche).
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
    /// Toucher une ligne en pointillés (coupée en ce moment) : la page de cette ligne.
    let onCutLineTap: (String) -> Void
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

        applyMapStyle(to: mapView, satellite: isSatellite)

        // Le toucher d'une ligne coupée attend qu'un deuxième toucher n'arrive pas : toucher deux fois
        // pour zoomer près d'une ligne en pointillés n'ouvre pas sa page.
        let doubleTap = UITapGestureRecognizer()
        doubleTap.numberOfTapsRequired = 2
        doubleTap.delegate = context.coordinator
        mapView.addGestureRecognizer(doubleTap)
        let cutTap = UITapGestureRecognizer(target: context.coordinator, action: #selector(Coordinator.handleCutTap(_:)))
        cutTap.delegate = context.coordinator
        cutTap.require(toFail: doubleTap)
        mapView.addGestureRecognizer(cutTap)

        context.coordinator.mapView = mapView
        context.coordinator.setInitialRegion(region)

        return mapView
    }

    func updateUIView(_ mapView: MKMapView, context: Context) {
        let coord = context.coordinator
        coord.setAnimating(isShown)
        coord.follow(viewModel.stopFocus?.vehicleId)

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

    final class Coordinator: NSObject, MKMapViewDelegate, UIGestureRecognizerDelegate {
        let owner: LiveMapRepresentable
        weak var mapView: MKMapView?

        // Diff state
        private var vehicleAnnotations:   [String: VehicleAnnotation]    = [:]
        private var stopAnnotations:      [String: MergedStopAnnotation] = [:]
        /// Morceaux du tracé de chaque ligne (un seul quand rien ne la coupe), par tracé et coupures en cours.
        private var busOverlaysById:      [String: [MKPolyline]]         = [:]
        private var transitOverlaysById:  [String: [MKPolyline]]         = [:]
        private var overlayColors:        [ObjectIdentifier: (UIColor, CGFloat)] = [:]
        /// Morceaux en pointillés (la ligne n'y roule pas en ce moment), avec leur ligne pour le toucher.
        private var dottedOverlays:       [ObjectIdentifier: (polyline: MKPolyline, line: String)] = [:]

        // Coupures du réseau
        /// Coupures dessinées maintenant, par ligne (en majuscules).
        private var cutsByLine: [String: [NetworkCuts.MapCut]] = [:]
        private var cutsState: (file: NetworkCutsFile?, now: Int64, preview: NetworkCut?)?
        /// Marque de chaque arrêt (ligne qui ne passe plus), calculée à la demande pour les arrêts affichés.
        private var stopMarks: [String: NetworkCuts.StopMark] = [:]

        // Animation
        private lazy var clock = AnimationClock(rate: 10) { [weak self] time in self?.applyAnimationTick(time) }
        /// Le dernier pas des véhicules ; `nil` quand la carte vient de se montrer, ils y sont alors tous remis à leur place.
        private var lastStep: CFTimeInterval?
        private var currentZoomLevel: Double = 12

        // Véhicule suivi
        private var followedId: String?
        private var miniatureStage: MiniatureStage?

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

        /// Arrête l'horloge d'animation pendant que la carte est cachée, la relance quand elle revient.
        func setAnimating(_ animating: Bool) {
            guard animating != clock.isRunning else { return }
            if animating {
                lastStep = nil
                clock.start()
                miniatureStage?.start()
            } else {
                clock.stop()
                miniatureStage?.stop()
            }
        }

        func tearDown() {
            setAnimating(false)
            regionDebounce?.cancel()
        }

        private var lastExpirySweep: CFTimeInterval = 0

        /// Fait avancer d'un pas (`MapStyle.vehicleStep`) les véhicules qui roulent ; les autres ne coûtent rien.
        private func applyAnimationTick(_ time: CFTimeInterval) {
            guard let viewpoint else { return }
            let step = MapStyle.shared.vehicleStep(zoom: viewpoint.zoom)
            if let lastStep, time - lastStep < step - 0.05 { return }
            // Une fois par seconde : un véhicule dont la position vient de devenir obsolète
            // (règle partagée `Vehicle.hideAfterSeconds`) quitte la carte sans attendre le prochain fetch.
            if time - lastExpirySweep >= 1 {
                lastExpirySweep = time
                removeVehicleAnnotations(ids: vehicleAnnotations.filter { !$0.value.vehicle.isShownOnMap }.map(\.key))
            }
            let animated = owner.viewModel.animatedVehicles
            var moved: [VehicleAnnotation] = []
            var glides: [(annotation: VehicleAnnotation, goal: CLLocationCoordinate2D)] = []
            for (id, annotation) in vehicleAnnotations {
                guard let vehicle = animated[id], vehicle.hasMoved(since: lastStep) else { continue }
                let place = vehicle.place(at: time)
                annotation.bearing = place.bearing
                moved.append(annotation)
                // De si près, il avance de plusieurs points entre deux pas : il glisse de l'un à l'autre
                if viewpoint.showsStreets || id == followedId {
                    glides.append((annotation, place.coordinate))
                } else {
                    annotation.coordinate = place.coordinate
                }
            }
            lastStep = time
            if !glides.isEmpty {
                UIView.animate(withDuration: step, delay: 0, options: [.curveLinear, .allowUserInteraction]) {
                    for glide in glides { glide.annotation.coordinate = glide.goal }
                }
            }
            if viewpoint.changesMarkers(since: shownViewpoint) {
                showVehicles(from: viewpoint)
            } else {
                // La miniature se remontre à chaque pas : le thème de la carte a pu changer
                if let followed, !moved.contains(where: { $0 === followed }) { moved.append(followed) }
                show(moved, from: viewpoint, glide: step)
            }
        }

        /// La carte bouge sous le doigt : ses véhicules la suivent à chaque image, sans attendre le prochain top de l'horloge.
        func mapViewDidChangeVisibleRegion(_ mapView: MKMapView) {
            guard clock.isRunning, let viewpoint else { return }
            if viewpoint.changesMarkers(since: shownViewpoint) {
                showVehicles(from: viewpoint)
            } else if let followed {
                show([followed], from: viewpoint)
            }
        }

        // MARK: Véhicule suivi

        private var followed: VehicleAnnotation? { followedId.flatMap { vehicleAnnotations[$0] } }

        /// Suit ce véhicule : lui seul se montre en 3D, au premier plan.
        func follow(_ vehicleId: String?) {
            guard vehicleId != followedId else { return }
            followedId = vehicleId
            miniatureStage?.stop()
            miniatureStage = nil
            showVehicles()
        }

        /// La miniature du véhicule suivi, vue de là où il est ; `nil` si on ne sait pas vers où il va, donc comment la tourner.
        private func miniature(of annotation: VehicleAnnotation, from viewpoint: Viewpoint, glide: TimeInterval) -> VehicleLook.Miniature? {
            guard annotation.bearing != 0, let mapView else { return nil }
            let stage = miniatureStage ?? openStage(for: annotation)
            // À plat, on la voit pareil où qu'elle soit
            let isFlat = viewpoint.pitch == 0
            let place = isFlat ? .zero : mapView.offsetFromCenter(of: annotation.coordinate)
            let view = MiniatureCamera(heading: viewpoint.rotation, pitch: viewpoint.pitch, shrink: isFlat ? 0 : mapView.shrink)
                .view(bearing: annotation.bearing, right: place.x, up: -place.y)
            let traits = mapView.traitCollection
            let isDark = traits.userInterfaceStyle == .dark && !lastAppliedSatellite
            let middleSide = MapMiniature.shared.side(zoom: viewpoint.zoom)
            let side = middleSide * view.size
            stage.look(view, light: isDark ? .night : .day, pixels: MapMiniature.shared.pixels(side: side, density: traits.displayScale), glide: glide)
            let width = MapMiniature.shared.HALO * side
            return VehicleLook.Miniature(
                canvas: stage.canvas, isPainted: stage.isPainted, side: side, foot: view.foot * middleSide,
                ground: CGSize(width: width, height: width * view.flatness)
            )
        }

        private func openStage(for annotation: VehicleAnnotation) -> MiniatureStage {
            let stage = MiniatureStage(model: annotation.model, line: annotation.vehicle.lineName) { [weak self] in self?.showVehicles() }
            if clock.isRunning { stage.start() }
            miniatureStage = stage
            return stage
        }

        // MARK: Apparence des véhicules

        /// D'où l'on regarde la carte : ce dont dépend l'apparence de tous ses véhicules.
        private struct Viewpoint {
            let zoom: Double
            /// Le haut de l'écran, en degrés depuis le nord.
            let rotation: Double
            /// L'inclinaison de la carte, en degrés ; 0 vue d'aplomb.
            let pitch: Double

            var showsBodies: Bool { zoom >= MapStyle.shared.ZOOM_VEHICLE_BODY }
            var showsStreets: Bool { zoom >= MapStyle.shared.ZOOM_MINIATURES }

            /// Faux si les marqueurs se voient comme depuis `other` : faire glisser la carte ne les change pas.
            func changesMarkers(since other: Viewpoint?) -> Bool {
                guard let other else { return true }
                return abs(rotation - other.rotation) > 0.01 || showsBodies != other.showsBodies
            }
        }

        /// Celui des marqueurs tels qu'ils sont à l'écran.
        private var shownViewpoint: Viewpoint?

        private var viewpoint: Viewpoint? {
            guard let mapView else { return nil }
            let camera = mapView.camera
            return Viewpoint(zoom: mapView.zoomLevel, rotation: camera.heading, pitch: camera.pitch < 0.5 ? 0 : camera.pitch)
        }

        private func showVehicles() {
            if let viewpoint { showVehicles(from: viewpoint) }
        }

        private func showVehicles(from viewpoint: Viewpoint) {
            shownViewpoint = viewpoint
            show(Array(vehicleAnnotations.values), from: viewpoint)
        }

        /// - Parameter glide: le temps qu'a la miniature pour venir à sa nouvelle place ; 0 quand la carte bouge.
        private func show(_ annotations: [VehicleAnnotation], from viewpoint: Viewpoint, glide: TimeInterval = 0) {
            // Un seul envoi à l'écran pour tous les véhicules : avec un envoi chacun, l'interface attendait à chaque fois
            CATransaction.begin()
            for annotation in annotations {
                // MapKit a pu donner la vue d'un véhicule sorti de l'écran à un autre
                guard let view = annotation.annotationView, view.annotation === annotation else { continue }
                show(annotation, on: view, from: viewpoint, glide: glide)
            }
            CATransaction.commit()
        }

        private func show(_ annotation: VehicleAnnotation, on view: VehicleAnnotationView, from viewpoint: Viewpoint, glide: TimeInterval) {
            let look: VehicleLook = annotation.id == followedId ? .followed(miniature(of: annotation, from: viewpoint, glide: glide))
                : viewpoint.showsBodies ? .marker : .dot
            view.apply(
                vehicle: annotation.vehicle, heading: annotation.bearing == 0 ? nil : annotation.bearing - viewpoint.rotation, look: look, glide: glide
            )
        }

        // MARK: Couleurs de lignes

        /// Purge les images et tracés rendus avec l'ancienne palette ; les tracés sont ré-ajoutés par le prochain
        /// `syncPolylineOverlays`.
        func refreshLineColors() {
            guard let mapView else { return }
            MarkerImageCache.clearAll()
            for annotation in vehicleAnnotations.values { annotation.annotationView?.invalidateLineColors() }
            showVehicles()
            forEachStopView { view, stop in
                view.invalidateLineColors()
                view.apply(stop: stop, showBadges: showsStopBadges, mark: stopMark(stop))
            }
            let overlays = (Array(busOverlaysById.values) + Array(transitOverlaysById.values)).flatMap { $0 }
            busOverlaysById.removeAll()
            transitOverlaysById.removeAll()
            overlayColors.removeAll()
            dottedOverlays.removeAll()
            mapView.removeOverlays(overlays)
        }

        // MARK: Diff annotations

        func syncVehicleAnnotations(_ vehicles: [Vehicle], animated: [String: AnimatedVehicle]) {
            guard let mapView else { return }

            let incomingIDs = Set(vehicles.map(\.id))
            let currentIDs  = Set(vehicleAnnotations.keys)

            removeVehicleAnnotations(ids: Array(currentIDs.subtracting(incomingIDs)))

            // Ajouts et mises à jour ; l'horloge fait le reste
            var toAdd: [VehicleAnnotation] = []
            var toRedraw: [VehicleAnnotation] = []
            for vehicle in vehicles {
                if let existing = vehicleAnnotations[vehicle.id] {
                    if existing.vehicle.lineName != vehicle.lineName || existing.vehicle.vehicleType != vehicle.vehicleType { toRedraw.append(existing) }
                    existing.vehicle = vehicle
                } else {
                    let place = animated[vehicle.id]?.place(at: CACurrentMediaTime()) ?? (coordinate: vehicle.coordinate, bearing: vehicle.bearing)
                    let annotation = VehicleAnnotation(vehicle: vehicle, coordinate: place.coordinate, bearing: place.bearing)
                    vehicleAnnotations[vehicle.id] = annotation
                    toAdd.append(annotation)
                }
            }
            if !toAdd.isEmpty { mapView.addAnnotations(toAdd) }
            if !toRedraw.isEmpty, let viewpoint { show(toRedraw, from: viewpoint) }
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

        /// Nouvelle lecture des coupures, nouvelle minute ou aperçu : recalcule les lignes en pointillés (au
        /// prochain `syncPolylineOverlays`, qui ne redessine que les lignes dont les coupures changent) et les
        /// marques d'arrêts.
        func updateCuts(file: NetworkCutsFile?, now: Int64, preview: NetworkCut?) {
            if let state = cutsState, state.file === file, state.now == now, state.preview === preview { return }
            cutsState = (file, now, preview)
            let mapCuts = preview.map { [NetworkCuts.shared.previewCut(cut: $0, nowEpoch: now)].compactMap { $0 } }
                ?? NetworkCuts.shared.mapCuts(file: file, nowEpoch: now)
            cutsByLine = Dictionary(grouping: mapCuts) { $0.line.uppercased() }
            stopMarks.removeAll()
            forEachStopView { view, stop in view.apply(stop: stop, showBadges: showsStopBadges, mark: stopMark(stop)) }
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
                nameKey:   { $0.name },
                coordsKey: { $0.clLocationCoordinates },
                colorKey:  { (UIColor($0.lineColor), $0.lineWidth) },
                cache:     &busOverlaysById,
                mapView:   mapView
            )
            syncOverlayGroup(
                incoming:  transitLines,
                idKey:     { $0.id },
                nameKey:   { $0.name },
                coordsKey: { $0.clLocationCoordinates },
                colorKey:  { (UIColor($0.lineColor), $0.lineWidth) },
                cache:     &transitOverlaysById,
                mapView:   mapView
            )
        }

        /// Une ligne coupée en ce moment se dessine en morceaux, pleins et en pointillés (`NetworkCuts.linePieces`) :
        /// ses coupures font partie de la clé de chaque tracé, qui se redessine quand elles changent.
        private func syncOverlayGroup<Line>(
            incoming: [Line],
            idKey: (Line) -> String,
            nameKey: (Line) -> String,
            coordsKey: (Line) -> [CLLocationCoordinate2D],
            colorKey: (Line) -> (UIColor, CGFloat),
            cache: inout [String: [MKPolyline]],
            mapView: MKMapView
        ) {
            func key(_ line: Line) -> String {
                let cuts = cutsByLine[nameKey(line).uppercased()] ?? []
                return cuts.isEmpty ? idKey(line) : "\(idKey(line))|\(cuts.map(\.cut.id).joined(separator: ","))"
            }
            let incomingIDs = Set(incoming.map(key))

            // Retraits
            for id in Set(cache.keys).subtracting(incomingIDs) {
                guard let polys = cache.removeValue(forKey: id) else { continue }
                for poly in polys {
                    overlayColors.removeValue(forKey: ObjectIdentifier(poly))
                    dottedOverlays.removeValue(forKey: ObjectIdentifier(poly))
                }
                mapView.removeOverlays(polys)
            }

            // Ajouts (les lignes ne changent que lors d'un refetch rare, ou quand leurs coupures changent). Les
            // tracés d'une même ligne se découpent ensemble : là où l'aller et le retour se superposent, un seul
            // garde ses pointillés (`NetworkCuts.linePieces`).
            var solid: [MKPolyline] = []
            var dotted: [MKPolyline] = []
            let missing = incoming.filter { cache[key($0)] == nil && coordsKey($0).count >= 2 }
            for (lineKey, lines) in Dictionary(grouping: missing, by: { nameKey($0).uppercased() }) {
                let routes: [[CLLocationCoordinate2D]] = lines.map(coordsKey)
                let pieces = Self.pieces(of: routes, cuts: cutsByLine[lineKey] ?? [])
                for (line, linePieces) in zip(lines, pieces) {
                    var polys: [MKPolyline] = []
                    for piece in linePieces where piece.coords.count >= 2 {
                        var points = piece.coords
                        let poly = MKPolyline(coordinates: &points, count: points.count)
                        overlayColors[ObjectIdentifier(poly)] = colorKey(line)
                        if piece.cut {
                            dottedOverlays[ObjectIdentifier(poly)] = (poly, nameKey(line))
                            dotted.append(poly)
                        } else {
                            solid.append(poly)
                        }
                        polys.append(poly)
                    }
                    cache[key(line)] = polys
                }
            }
            // Les polylignes restent sous les annotations. Les pointillés passent sous les tracés pleins :
            // là où une autre ligne roule sur la même voie, c'est elle qu'on voit.
            if !solid.isEmpty { mapView.addOverlays(solid, level: .aboveRoads) }
            for poly in dotted { mapView.insertOverlay(poly, at: 0, level: .aboveRoads) }
        }

        /// Les tracés [routes] d'une ligne en morceaux pleins et en pointillés, selon ses coupures en cours [cuts].
        private static func pieces(of routes: [[CLLocationCoordinate2D]], cuts: [NetworkCuts.MapCut]) -> [[(coords: [CLLocationCoordinate2D], cut: Bool)]] {
            if cuts.isEmpty { return routes.map { [(coords: $0, cut: false)] } }
            let shared: [[LatLng]] = routes.map { route in route.map { LatLng(latitude: $0.latitude, longitude: $0.longitude) } }
            return NetworkCuts.shared.linePieces(routes: shared, cuts: cuts).map { route in
                route.map { piece -> (coords: [CLLocationCoordinate2D], cut: Bool) in
                    (coords: piece.points.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }, cut: piece.cut)
                }
            }
        }

        // MARK: Toucher une ligne coupée

        /// À cette distance du doigt (points d'écran), une ligne en pointillés est touchée.
        private static let cutTapTolerance: CGFloat = 22

        /// Le toucher d'une ligne coupée (et le double toucher qu'il attend) s'ajoute à ceux de la carte
        /// (arrêts, véhicules, zoom), sans les gêner.
        func gestureRecognizer(_ gestureRecognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
            true
        }

        /// Un toucher près d'une ligne en pointillés, hors d'un marqueur, ouvre la page de la ligne la plus proche.
        @objc func handleCutTap(_ gesture: UITapGestureRecognizer) {
            guard gesture.state == .ended, let mapView, !dottedOverlays.isEmpty else { return }
            let point = gesture.location(in: mapView)
            var hit = mapView.hitTest(point, with: nil)
            while let view = hit {
                if view is MKAnnotationView { return }
                hit = view.superview
            }
            var best: (line: String, distance: CGFloat)?
            for (polyline, line) in dottedOverlays.values {
                let distance = Self.distance(from: point, to: polyline, on: mapView)
                if distance <= Self.cutTapTolerance, distance < best?.distance ?? .infinity { best = (line, distance) }
            }
            if let best { owner.onCutLineTap(best.line) }
        }

        /// Distance en points d'écran entre [point] et la polyligne [polyline].
        private static func distance(from point: CGPoint, to polyline: MKPolyline, on mapView: MKMapView) -> CGFloat {
            let mapPoints = polyline.points()
            var previous: CGPoint?
            var best = CGFloat.infinity
            for i in 0..<polyline.pointCount {
                let current = mapView.convert(mapPoints[i].coordinate, toPointTo: mapView)
                if let a = previous {
                    let dx = current.x - a.x, dy = current.y - a.y
                    let lengthSquared = dx * dx + dy * dy
                    let t = lengthSquared == 0 ? 0 : max(0, min(1, ((point.x - a.x) * dx + (point.y - a.y) * dy) / lengthSquared))
                    best = min(best, hypot(a.x + t * dx - point.x, a.y + t * dy - point.y))
                }
                previous = current
            }
            return best
        }

        // MARK: Badges des arrêts

        private var showsStopBadges: Bool { currentZoomLevel >= MapStyle.shared.ZOOM_STOP_BADGES }

        /// Au zoom des rues, les arrêts portent les badges de leurs lignes.
        private func refreshStopBadges(for zoom: Double) {
            let before = showsStopBadges
            currentZoomLevel = zoom
            guard showsStopBadges != before else { return }
            forEachStopView { view, stop in view.apply(stop: stop, showBadges: showsStopBadges, mark: stopMark(stop), animated: true) }
        }

        /// Les arrêts à l'écran.
        private func forEachStopView(_ body: (MergedStopAnnotationView, MergedStop) -> Void) {
            guard let mapView else { return }
            for annotation in stopAnnotations.values {
                if let view = mapView.view(for: annotation) as? MergedStopAnnotationView { body(view, annotation.stop) }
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
                vehicle.annotationView = view
                if vehicle.id == followedId { miniatureStage?.refresh() }
                if let viewpoint { show(vehicle, on: view, from: viewpoint, glide: 0) }
                return view

            case let stop as MergedStopAnnotation:
                let view = mapView.dequeueReusableAnnotationView(
                    withIdentifier: MergedStopAnnotationView.identifier,
                    for: stop
                ) as? MergedStopAnnotationView ?? MergedStopAnnotationView(annotation: stop, reuseIdentifier: MergedStopAnnotationView.identifier)
                view.annotation = stop
                view.apply(stop: stop.stop, showBadges: showsStopBadges, mark: stopMark(stop.stop))
                return view

            default:
                return nil
            }
        }

        func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            guard let poly = overlay as? MKPolyline else { return MKOverlayRenderer(overlay: overlay) }
            let renderer = MKPolylineRenderer(polyline: poly)
            if let (color, width) = overlayColors[ObjectIdentifier(poly)] {
                renderer.strokeColor = color
                renderer.lineWidth = width
            } else {
                renderer.strokeColor = UIColor(Color(hex: AppColors.shared.routeUnknown))
                renderer.lineWidth = 3
            }
            // Coupée en ce moment : des points de l'épaisseur du tracé (trait nul aux bouts ronds), à sa couleur.
            if dottedOverlays[ObjectIdentifier(poly)] != nil {
                renderer.lineDashPattern = MapStyle.shared.CUT_DOT_PATTERN.map { NSNumber(value: $0.doubleValue * Double(renderer.lineWidth)) }
            }
            renderer.lineCap = .round
            renderer.lineJoin = .round
            renderer.alpha = CGFloat(MapStyle.shared.routeOpacity)
            return renderer
        }

        func mapView(_ mapView: MKMapView, didSelect annotation: MKAnnotation) {
            switch annotation {
            case let v as VehicleAnnotation:
                if v.id == followedId { miniatureStage?.touch() } else { owner.onVehicleTap(v.vehicle) }
            case let s as MergedStopAnnotation:
                owner.selectedMergedStop = s.stop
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
            refreshStopBadges(for: zoom)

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
    /// Niveau de zoom (grille partagée `MapStyle`), le même que la carte soit tournée, inclinée ou non.
    var zoomLevel: Double {
        let degrees = 360 * groundWidth(at: bounds.midY) / MKMapSize.world.width
        return MapStyle.shared.zoomLevel(longitudeDelta: degrees, widthPoints: Double(bounds.width))
    }

    /// De combien le sol rapetisse à chaque point d'écran vers le haut, sa taille au milieu valant 1 (`MiniatureCamera`).
    var shrink: Double {
        let step = bounds.height / 4
        return (groundWidth(at: bounds.midY) / groundWidth(at: bounds.midY + step) - 1) / step
    }

    func offsetFromCenter(of coordinate: CLLocationCoordinate2D) -> CGPoint {
        let place = convert(coordinate, toPointTo: self)
        return CGPoint(x: place.x - bounds.midX, y: place.y - bounds.midY)
    }

    /// Ce que l'écran montre d'un bord à l'autre à cette hauteur, en points de carte.
    private func groundWidth(at y: CGFloat) -> Double {
        let left = MKMapPoint(convert(CGPoint(x: bounds.minX, y: y), toCoordinateFrom: self))
        let right = MKMapPoint(convert(CGPoint(x: bounds.maxX, y: y), toCoordinateFrom: self))
        return hypot(right.x - left.x, right.y - left.y)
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
