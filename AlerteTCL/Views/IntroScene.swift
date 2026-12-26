import Shared
import SwiftUI

/// La scène de l'accueil : l'icône de l'application, dont le tram se réveille et dont le disque s'ouvre jusqu'à remplir
/// l'écran, puis les véhicules des lignes choisies et le repère de position. À la fin, la vraie carte apparaît dessous. Les
/// places et les mouvements viennent du module partagé (`StageShot`, `WelcomeMove`). Parité Android IntroScene.
struct IntroScene: UIViewRepresentable {
    let cast: WelcomeCast
    let shot: StageShot
    let isStill: Bool
    /// L'icône s'ouvre : la carte du bas peut monter.
    let onOpen: () -> Void
    /// Les images de ce véhicule sont peintes.
    let onPainted: (Int32) -> Void
    /// Ce véhicule est sorti de l'image.
    let onGone: (Int32) -> Void
    /// L'accueil est fini, la vraie carte est découverte.
    let onUncovered: () -> Void

    func makeUIView(context: Context) -> IntroStageView {
        IntroStageView(shot: shot, isStill: isStill, isNight: isNight(context))
    }

    func updateUIView(_ stage: IntroStageView, context: Context) {
        stage.onOpen = onOpen
        stage.onPainted = onPainted
        stage.onGone = onGone
        stage.onUncovered = onUncovered
        stage.show(cast, shot, isNight: isNight(context))
    }

    private func isNight(_ context: Context) -> Bool { context.environment.colorScheme == .dark }
}

/// Aucune 3D ne tourne ici : le tram est un film, les autres véhicules sont des images. Le système joue leurs mouvements de
/// son côté, et rien de ce que l'application fait au même moment ne les saccade.
final class IntroStageView: UIView {
    var onOpen: (() -> Void)?
    var onPainted: ((Int32) -> Void)?
    var onGone: ((Int32) -> Void)?
    var onUncovered: (() -> Void)?

    private let isStill: Bool
    private var isNight: Bool
    private var shot: StageShot
    private let icon: IconBackdrop
    private let backdrop: StagedBackdrop
    private let pin = StagedPin()
    private let painter = StillPainter(priority: .userInitiated)
    private var vehicles: [Int32: StagedVehicle] = [:]
    /// Celui qui est là, ou qui arrive.
    private var current: StagedVehicle?
    private var isAwake = false
    private var isOpen = false

    init(shot: StageShot, isStill: Bool, isNight: Bool) {
        self.shot = shot
        self.isStill = isStill
        self.isNight = isNight
        icon = IconBackdrop(width: shot.area.width, height: shot.area.height)
        backdrop = StagedBackdrop(icon: icon, tipY: shot.tipY)
        super.init(frame: .zero)
        backgroundColor = .systemBackground
        accessibilityElementsHidden = true
        addSubview(backdrop)
        addSubview(pin)
        addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(touch)))
        if isStill {
            open()
        } else {
            // Un téléphone qui ne lit pas le film garde son image fixe, et passe à la suite
            DispatchQueue.main.asyncAfter(deadline: .now() + WelcomeStage.shared.WAITS_FOR_FILM) { [weak self] in self?.wake() }
        }
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) n'est pas utilisé") }

    func show(_ cast: WelcomeCast, _ shot: StageShot, isNight: Bool) {
        let previous = self.shot
        let isRepainted = isNight != self.isNight
        self.shot = shot
        self.isNight = isNight
        if isRepainted, isOpen { backdrop.dress(isNight: isNight) }
        for member in cast.members { follow(member, isRepainted: isRepainted) }
        for (id, vehicle) in vehicles where !cast.members.contains(where: { $0.id == id }) {
            vehicle.removeFromSuperview()
            vehicles[id] = nil
        }
        pin.follow(shot, beside: picture, isStill: isStill)
        if shot != previous { arrange() }
        if shot.ending != previous.ending { finish() }
    }

    // MARK: L'icône s'ouvre

    /// Le film commence : l'icône attend que le tram prenne son élan, puis elle s'ouvre.
    private func wake() {
        guard !isAwake else { return }
        isAwake = true
        DispatchQueue.main.asyncAfter(deadline: .now() + WelcomeStage.shared.OPENS_AFTER) { [weak self] in self?.open() }
    }

    private func open() {
        isOpen = true
        backdrop.open(isNight: isNight, isStill: isStill)
        arrange()
        DispatchQueue.main.async { [weak self] in self?.onOpen?() }
    }

    // MARK: Les véhicules

    private func follow(_ member: WelcomeCast.Member, isRepainted: Bool) {
        let vehicle = vehicles[member.id] ?? enter(member)
        let hasNewSign = vehicle.sign != member.vehicle
        if let film = vehicle.content as? FilmScreenView {
            film.show(.welcome, isNight: isNight)
            film.play()
            // Le tram de l'icône n'a pas de girouette : quand sa ligne est choisie, il se réjouit seulement
            if hasNewSign, !member.vehicle.line.isEmpty { vehicle.enjoy() }
        } else if isRepainted || hasNewSign {
            paint(member, on: vehicle)
        }
        vehicle.sign = member.vehicle
        if member.role == .present {
            current = vehicle
        } else if member.role == .leaving, !vehicle.isLeaving {
            vehicle.leave(isStill: isStill) { [weak self] in self?.onGone?(member.id) }
        }
    }

    private func enter(_ member: WelcomeCast.Member) -> StagedVehicle {
        let picture = member.picture(isStill: isStill)
        let film = picture == .film ? FilmScreenView() : nil
        film?.onShown = { [weak self] in self?.wake() }
        let vehicle = StagedVehicle(film ?? UIView(), picture: picture)
        vehicle.stand(at: place(of: picture))
        insertSubview(vehicle, belowSubview: pin)
        vehicles[member.id] = vehicle
        return vehicle
    }

    /// Le moteur 3D peint ses visages, sa ligne sur sa girouette ; s'il n'y arrive pas, le dessin de l'application les remplace.
    private func paint(_ member: WelcomeCast.Member, on vehicle: StagedVehicle) {
        let sign = member.vehicle
        let light = isNight ? StageLight.night : .day
        let width = Int32(StillVehicle.companion.DRAWING_WIDTH * traitCollection.displayScale)
        let height = StillVehicle.companion.drawingHeight(width: width)
        painter.paint(sign.model) { still, renderer in
            try WelcomeFace.entries.map { face in
                try renderer.picture(still.drawing(sign: sign, face: face, light: light, width: width), width: Int(width), height: Int(height))
            }
        } onPainted: { [weak self, weak vehicle] faces in
            guard let self, let vehicle, !vehicle.isLeaving else { return }
            vehicle.wear(faces ?? [UIImage(named: "Vehicules/\(sign.model.key)-grand")?.cgImage].compactMap { $0 }, in: shot, isStill: isStill)
            onPainted?(member.id)
        }
    }

    @objc private func touch(_ tap: UITapGestureRecognizer) {
        guard !isStill, let current, current.isTouched(by: tap) else { return }
        current.enjoy()
    }

    // MARK: Les places

    private var picture: WelcomePicture { current?.picture ?? .drawing }

    private func place(of picture: WelcomePicture) -> Placement {
        isOpen || picture == .drawing ? shot.vehicle(picture: picture) : icon.tram
    }

    /// Chacun glisse vers sa nouvelle place, comme au bout d'un ressort sans rebond.
    private func arrange() {
        let settle = { [self] in
            backdrop.stand(tipY: shot.tipY)
            for vehicle in vehicles.values { vehicle.stand(at: place(of: vehicle.picture)) }
            pin.stand(at: shot.pin(picture: picture))
        }
        if isStill { return settle() }
        UIView.animate(springDuration: WelcomeStage.shared.SPRING_DURATION, bounce: 0, options: .allowUserInteraction, animations: settle)
    }

    // MARK: La fin

    private func finish() {
        if isStill { return DispatchQueue.main.async { [weak self] in self?.onUncovered?() } }
        if shot.ending == .located { current?.enjoy() }
        uncover()
    }

    /// La vraie carte apparaît par un disque qui grandit, comme l'icône au début, ouvert là où elle met notre position.
    private func uncover() {
        let center = CGPoint(x: bounds.midX, y: shot.area.mapCenter)
        let mask = CAShapeLayer()
        mask.fillRule = .evenOdd
        mask.path = screen(without: CGRect(around: center, radius: hypot(center.x, max(center.y, bounds.maxY - center.y))))
        let opening = CABasicAnimation(keyPath: "path")
        opening.fromValue = screen(without: CGRect(around: center, radius: 0.1))
        opening.beginTime = CACurrentMediaTime() + WelcomeStage.shared.MAP_OPENS_AFTER
        opening.duration = WelcomeStage.shared.MAP_OPENS_IN
        opening.fillMode = .backwards
        opening.timingFunction = CAMediaTimingFunction(name: .easeInEaseOut)
        layer.mask = mask
        mask.play(opening, forKey: "ouverture") { [weak self] in self?.onUncovered?() }
    }

    private func screen(without disc: CGRect) -> CGPath {
        let path = CGMutablePath()
        path.addRect(bounds)
        path.addEllipse(in: disc)
        return path
    }
}
