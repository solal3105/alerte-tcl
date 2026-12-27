import Shared
import SwiftUI

/// Une image de la scène de l'accueil, posée par son point d'appui (`PictureFrame`) : sa place sur l'écran, et par-dessus le
/// mouvement qu'elle joue (`WelcomeMove`).
class StagedPicture: UIView {
    /// Combien de points mesure une unité, avant que la place ne mette l'image à son échelle.
    private static let unit = 100.0
    let content: UIView
    private var moves = 0

    init(_ content: UIView, in picture: PictureFrame) {
        self.content = content
        super.init(frame: .zero)
        content.bounds = CGRect(x: 0, y: 0, width: picture.width * Self.unit, height: picture.height * Self.unit)
        content.layer.anchorPoint = CGPoint(x: picture.baseX / picture.width, y: picture.baseY / picture.height)
        content.center = .zero
        addSubview(content)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) n'est pas utilisé") }

    func stand(at place: Placement) {
        center = CGPoint(x: place.x, y: place.y)
        transform = CGAffineTransform(scaleX: place.scale / Self.unit, y: place.scale / Self.unit)
    }

    /// Joue `move` à la place du précédent ; `onEnd` n'est appelé que s'il va au bout.
    func play(_ move: WelcomeMove, as posture: KeyPath<PicturePose, PicturePose> = \.self, repeats: Bool = false, onEnd: (() -> Void)? = nil) {
        let steps = Int((60 * move.duration).rounded(.up))
        let poses = (0...steps).map { move.at(time: move.duration * Double($0) / Double(steps))[keyPath: posture] }
        let slide = CAKeyframeAnimation(keyPath: "transform")
        slide.values = poses.map { NSValue(caTransform3D: Self.transform($0)) }
        let fade = CAKeyframeAnimation(keyPath: "opacity")
        fade.values = poses.map(\.alpha)
        let motion = CAAnimationGroup()
        motion.animations = [slide, fade]
        motion.duration = move.duration
        motion.repeatCount = repeats ? .infinity : 1
        // Sans cela, il s'arrêterait dès que l'application passe en arrière-plan
        motion.isRemovedOnCompletion = !repeats
        content.layer.transform = Self.transform(poses[steps])
        content.layer.opacity = Float(poses[steps].alpha)
        moves += 1
        content.layer.play(motion, forKey: "mouvement") { [weak self, moves] in
            if self?.moves == moves { onEnd?() }
        }
    }

    private static func transform(_ pose: PicturePose) -> CATransform3D {
        let moved = CATransform3DMakeTranslation(pose.x * unit, pose.y * unit, 0)
        return CATransform3DScale(CATransform3DRotate(moved, pose.tilt * .pi / 180, 0, 0, 1), pose.scaleX, pose.scaleY, 1)
    }
}

/// Un véhicule de la scène : le film du tram de l'icône, ou les images d'un autre, une par visage (`WelcomeFace`).
final class StagedVehicle: StagedPicture {
    let picture: WelcomePicture
    /// Le modèle et ce qui est écrit sur sa girouette, dès qu'on les lui a demandés.
    var sign: IntroVehicle?
    private(set) var isLeaving = false
    private var isDriving: Bool
    private var faces: [CGImage] = []

    init(_ content: UIView, picture: WelcomePicture) {
        self.picture = picture
        isDriving = picture == .drawing
        super.init(content, in: picture.frame)
    }

    /// Ses images sont peintes : il arrive ou, s'il était déjà là, il est content de sa nouvelle girouette.
    func wear(_ faces: [CGImage], in shot: StageShot, isStill: Bool) {
        let isHere = !self.faces.isEmpty
        self.faces = faces
        content.layer.contents = faces.first
        guard !isStill else { return }
        blink()
        if isHere { enjoy() } else { play(WelcomeMove.companion.arrival(shot: shot)) { [weak self] in self?.isDriving = false } }
    }

    func isTouched(by tap: UITapGestureRecognizer) -> Bool { content.bounds.contains(tap.location(in: content)) }

    /// Il se réjouit ; pas tant qu'il roule.
    func enjoy() {
        guard !isDriving else { return }
        play(WelcomeMove.companion.JOY)
        guard let happy = face(.happy) else { return }
        let smile = CABasicAnimation(keyPath: "contents")
        smile.fromValue = happy
        smile.toValue = happy
        smile.duration = WelcomeFace.companion.JOY
        content.layer.add(smile, forKey: "sourire")
    }

    /// Il s'en va ; s'il n'était pas encore arrivé, il s'efface en roulant.
    func leave(isStill: Bool, onGone: @escaping () -> Void) {
        isLeaving = true
        if isStill {
            DispatchQueue.main.async(execute: onGone)
        } else if isDriving {
            UIView.animate(withDuration: WelcomeStage.shared.FADES_IN) { self.alpha = 0 } completion: { _ in onGone() }
        } else {
            isDriving = true
            play(WelcomeMove.companion.departure(picture: picture), onEnd: onGone)
        }
    }

    /// Il cligne des yeux de temps en temps.
    private func blink() {
        guard let calm = face(.calm), let blinking = face(.blinking) else { return }
        let rhythm = WelcomeFace.companion
        let blinks = rhythm.BLINKS.map(\.doubleValue)
        let gaze = CAKeyframeAnimation(keyPath: "contents")
        gaze.calculationMode = .discrete
        gaze.values = [calm] + blinks.flatMap { _ in [blinking, calm] }
        gaze.keyTimes = ([0] + blinks.flatMap { [$0, $0 + rhythm.BLINK] } + [rhythm.PERIOD]).map { NSNumber(value: $0 / rhythm.PERIOD) }
        gaze.duration = rhythm.PERIOD
        gaze.repeatCount = .infinity
        gaze.isRemovedOnCompletion = false
        content.layer.add(gaze, forKey: "regard")
    }

    /// Le dessin de l'application, qui le remplace si le téléphone ne sait pas le peindre, n'a qu'un visage.
    private func face(_ face: WelcomeFace) -> CGImage? {
        faces.count > 1 ? faces[Int(face.ordinal)] : nil
    }
}

/// Le repère de position et son ombre au sol. Il tombe à côté du véhicule et bondit en attendant la réponse, puis s'enfonce là
/// où la carte s'ouvre, ou disparaît.
final class StagedPin: UIView {
    private enum Role { case absent, waiting, sinking }

    private let image = StagedPicture(UIImageView(image: UIImage(named: "Repere")), in: WelcomePin.shared.PICTURE)
    private let shadow = StagedPicture(PinShadow(), in: WelcomePin.shared.SHADOW)
    private var role = Role.absent

    init() {
        super.init(frame: .zero)
        isHidden = true
        addSubview(shadow)
        addSubview(image)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) n'est pas utilisé") }

    func stand(at place: Placement) {
        shadow.stand(at: place)
        image.stand(at: place)
    }

    func follow(_ shot: StageShot, beside picture: WelcomePicture, isStill: Bool) {
        let role: Role = shot.ending == .located ? .sinking : shot.hasPin && shot.ending == nil ? .waiting : .absent
        guard role != self.role else { return }
        self.role = role
        let moves = WelcomeMove.companion
        switch role {
        case .waiting:
            stand(at: shot.pin(picture: picture))
            isHidden = false
            if !isStill { play(moves.pinFall(shot: shot, picture: picture)) { [weak self] in self?.play(moves.PIN_WAITS, repeats: true) } }
        case .sinking:
            if !isStill { play(moves.PIN_SINKS) }
        case .absent:
            if isStill { isHidden = true } else { play(moves.PIN_LEAVES) { [weak self] in self?.isHidden = true } }
        }
    }

    private func play(_ move: WelcomeMove, repeats: Bool = false, onEnd: (() -> Void)? = nil) {
        shadow.play(move, as: \.shadow, repeats: repeats)
        image.play(move, repeats: repeats, onEnd: onEnd)
    }
}

/// Un ovale d'ombre, plus dense en son milieu.
private final class PinShadow: UIView {
    override class var layerClass: AnyClass { CAGradientLayer.self }

    init() {
        super.init(frame: .zero)
        guard let gradient = layer as? CAGradientLayer else { return }
        gradient.spread(WelcomePin.shared.SHADOW_OPACITIES.map { UIColor.black.withAlphaComponent($0.doubleValue).cgColor })
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) n'est pas utilisé") }
}

/// Le décor de l'icône (`IconBackdrop`) : son disque vert, son anneau, son secteur bleu et l'ombre peinte sous le tram. Il
/// est dessiné une fois, ouvert et autour de la pointe du secteur ; il part de la taille de l'icône et grandit depuis cette
/// pointe jusqu'à remplir l'écran.
final class StagedBackdrop: UIView {
    private let icon: IconBackdrop
    private let tipY: Double
    private let opened: IconBackdrop.Disc
    private let figure = CALayer()
    private let green = CAGradientLayer()
    private let blue = CAGradientLayer()
    private let ring = CALayer()
    private let shade = CALayer()

    init(icon: IconBackdrop, tipY: Double) {
        self.icon = icon
        self.tipY = tipY
        opened = icon.disc(opening: 1, tipY: tipY)
        super.init(frame: .zero)
        let center = CGPoint(x: opened.x - opened.tipX, y: opened.y - opened.tipY)
        let edge = CGRect(around: center, radius: opened.ringRadius)
        let margin = (1 - opened.radius / opened.ringRadius) / 2
        green.frame = edge
        green.cornerRadius = opened.ringRadius
        green.startPoint = CGPoint(x: 0.5, y: margin)
        green.endPoint = CGPoint(x: 0.5, y: 1 - margin)
        green.locations = [0, 0.45, 1]

        let sector = CGMutablePath()
        sector.move(to: .zero)
        sector.addRelativeArc(center: center, radius: opened.ringRadius, startAngle: opened.sectorStart * .pi / 180, delta: opened.sectorSweep * .pi / 180)
        sector.closeSubpath()
        let slice = CAShapeLayer()
        slice.path = sector
        blue.bounds = CGRect(around: .zero, radius: 1.428 * opened.radius)
        blue.locations = [0.53, 1]
        blue.mask = slice

        ring.frame = edge
        ring.cornerRadius = opened.ringRadius
        ring.borderWidth = opened.ringRadius - opened.radius

        shade.frame = CGRect(around: center, radius: opened.radius)
        shade.cornerRadius = opened.radius
        shade.masksToBounds = true
        shade.contents = UIImage(named: "IconeOmbre")?.cgImage

        [green, blue, ring, shade].forEach(figure.addSublayer)
        layer.addSublayer(figure)
        figure.transform = transform(of: icon.disc(opening: 0, tipY: tipY))
        dress(isNight: false)
        stand(tipY: tipY)
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) n'est pas utilisé") }

    /// La pointe du secteur va à cette hauteur ; le disque continue de remplir l'écran.
    func stand(tipY: Double) {
        let disc = icon.disc(opening: 1, tipY: tipY)
        center = CGPoint(x: disc.tipX, y: disc.tipY)
        transform = CGAffineTransform(scaleX: disc.radius / opened.radius, y: disc.radius / opened.radius)
    }

    /// Grandit de l'icône à tout l'écran ; au thème sombre, la nuit tombe en même temps.
    func open(isNight: Bool, isStill: Bool) {
        let day = colors(isNight: false), night = colors(isNight: true)
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        figure.transform = CATransform3DIdentity
        shade.opacity = 0
        dress(isNight: isNight)
        CATransaction.commit()
        guard !isStill else { return }
        let discs = (0...60).map { icon.disc(opening: Double($0) / 60, tipY: tipY) }
        figure.unroll("transform", discs.map { NSValue(caTransform3D: transform(of: $0)) })
        shade.unroll("opacity", discs.map(\.shadow))
        guard isNight else { return }
        green.unroll("colors", [day.green, night.green])
        blue.unroll("colors", [day.blue, night.blue])
        ring.unroll("borderColor", [day.ring, night.ring])
    }

    /// Ses couleurs de jour ou de nuit.
    func dress(isNight: Bool) {
        let colors = colors(isNight: isNight)
        green.colors = colors.green
        blue.spread(colors.blue)
        ring.borderColor = colors.ring
    }

    private func colors(isNight: Bool) -> (green: [CGColor], blue: [CGColor], ring: CGColor) {
        func shades(_ colors: [ThemedColor]) -> [CGColor] { colors.map { UIColor(Color(hex: $0.hex(darkTheme: isNight))).cgColor } }
        return (shades(AppColors.shared.iconGreen), shades(AppColors.shared.iconBlue), UIColor(white: 1, alpha: isNight ? 0.062 : 0.62).cgColor)
    }

    /// Ce disque, vu depuis celui qui remplit l'écran.
    private func transform(of disc: IconBackdrop.Disc) -> CATransform3D {
        let scale = disc.radius / opened.radius
        return CATransform3DScale(CATransform3DMakeTranslation(disc.tipX - opened.tipX, disc.tipY - opened.tipY, 0), scale, scale, 1)
    }
}

extension CALayer {
    /// Joue `animation`, à 120 images par seconde si l'écran le peut ; `onEnd` est appelé quand elle finit, ou qu'une autre
    /// prend sa place.
    func play(_ animation: CAAnimation, forKey key: String, onEnd: (() -> Void)? = nil) {
        animation.preferredFrameRateRange = CAFrameRateRange(minimum: 80, maximum: 120, preferred: 120)
        CATransaction.begin()
        CATransaction.setCompletionBlock(onEnd)
        add(animation, forKey: key)
        CATransaction.commit()
    }

    /// Passe par ces valeurs pendant que l'icône s'ouvre.
    fileprivate func unroll(_ property: String, _ values: [Any]) {
        let animation = CAKeyframeAnimation(keyPath: property)
        animation.values = values
        animation.duration = WelcomeStage.shared.OPENS_IN
        // La courbe du module partagé (`smooth`)
        animation.timingFunction = CAMediaTimingFunction(controlPoints: 1 / 3, 0, 2 / 3, 1)
        play(animation, forKey: property)
    }
}

private extension CAGradientLayer {
    /// Ces couleurs du centre vers les bords.
    func spread(_ colors: [CGColor]) {
        type = .radial
        startPoint = CGPoint(x: 0.5, y: 0.5)
        endPoint = CGPoint(x: 1, y: 1)
        self.colors = colors
    }
}

extension CGRect {
    /// Le carré autour d'un disque.
    init(around center: CGPoint, radius: Double) {
        self.init(x: center.x - radius, y: center.y - radius, width: 2 * radius, height: 2 * radius)
    }
}
