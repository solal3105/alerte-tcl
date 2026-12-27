import Metal
import Shared
import SwiftUI

/// La toile transparente où le véhicule d'une fiche se peint en 3D tant qu'elle est à l'écran, au thème du téléphone. Il
/// tourne sous le doigt et réagit quand on le touche.
struct VehicleCanvas: UIViewRepresentable {
    let state: VehicleCanvasState
    /// Où le doigt peut le toucher, depuis le bas ; au-dessus, la toile n'est là que pour les sauts.
    let touchableHeight: CGFloat

    func makeUIView(context: Context) -> VehicleCanvasView {
        let view = VehicleCanvasView(touchableHeight: touchableHeight)
        state.light = light(context)
        state.open(on: view.metalLayer)
        view.onFrame = { [state] time, size in state.draw(at: time, size: size) }
        view.onTouch = { [state] in state.act { $0.touch() } }
        view.onDrag = { [state] step, speed in
            state.act { vehicle in
                vehicle.drag(share: step)
                if let speed { vehicle.letGo(speed: speed) }
            }
        }
        return view
    }

    func updateUIView(_ view: VehicleCanvasView, context: Context) {
        state.light = light(context)
    }

    private func light(_ context: Context) -> StageLight {
        context.environment.colorScheme == .dark ? .night : .day
    }
}

/// Suit une toile : sa scène s'ouvre avec elle.
@MainActor
final class VehicleCanvasState: ObservableObject {
    /// La 3D a peint sa première image.
    @Published private(set) var isShown = false
    fileprivate var light = StageLight.day
    private let model: VehicleModel
    private let prepare: (Model3D) -> LiveVehicle
    private var stage: VehicleStage<LiveVehicle>?

    /// - Parameter prepare: fait le véhicule à partir de son modèle, hors du fil de l'interface.
    init(model: VehicleModel, prepare: @escaping (Model3D) -> LiveVehicle) {
        self.model = model
        self.prepare = prepare
    }

    fileprivate func act(_ action: @escaping (LiveVehicle) -> Void) {
        stage?.act(action)
    }

    fileprivate func open(on layer: CAMetalLayer) {
        stage = VehicleStage(file: model.key, layer: layer, prepare: prepare) { [weak self] in self?.isShown = true }
    }

    fileprivate func draw(at time: CFTimeInterval, size: CGSize) {
        guard size.width > 0, size.height > 0 else { return }
        stage?.draw { [light] in $0.frame(now: time, light: light, width: Int32(size.width), height: Int32(size.height)) }
    }
}

/// La vue Metal d'une toile : l'horloge de l'écran, sa taille en points de l'écran et les gestes du doigt.
final class VehicleCanvasView: UIView, UIGestureRecognizerDelegate {
    var onFrame: ((CFTimeInterval, CGSize) -> Void)?
    var onTouch: (() -> Void)?
    /// Le doigt glisse sur le côté : son avancée, puis sa vitesse quand il se lève, en parts de la largeur de l'écran.
    var onDrag: ((_ step: Double, _ speed: Double?) -> Void)?
    private let touchableHeight: CGFloat
    private var link: CADisplayLink?
    /// Sa taille, en points de l'écran.
    private var size = CGSize.zero

    override class var layerClass: AnyClass { CAMetalLayer.self }
    var metalLayer: CAMetalLayer { layer as? CAMetalLayer ?? CAMetalLayer() }

    init(touchableHeight: CGFloat) {
        self.touchableHeight = touchableHeight
        super.init(frame: .zero)
        isOpaque = false
        let pan = UIPanGestureRecognizer(target: self, action: #selector(drag))
        pan.delegate = self
        addGestureRecognizer(pan)
        addGestureRecognizer(UITapGestureRecognizer(target: self, action: #selector(touch)))
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) n'est pas utilisé") }

    override func layoutSubviews() {
        super.layoutSubviews()
        let scale = window?.screen.scale ?? traitCollection.displayScale
        size = CGSize(width: (bounds.width * scale).rounded(), height: (bounds.height * scale).rounded())
    }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        link?.invalidate()
        link = nil
        guard window != nil else { return }
        let link = CADisplayLink(target: self, selector: #selector(tick))
        link.preferredFrameRateRange = CAFrameRateRange(minimum: 30, maximum: 60, preferred: 60)
        link.add(to: .main, forMode: .common)
        self.link = link
    }

    override func point(inside point: CGPoint, with event: UIEvent?) -> Bool {
        bounds.contains(point) && point.y > bounds.height - touchableHeight
    }

    /// Le doigt qui part vers le haut ou vers le bas fait défiler ce qu'il y a dessous.
    override func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard let pan = recognizer as? UIPanGestureRecognizer else { return true }
        let speed = pan.velocity(in: self)
        return abs(speed.x) > abs(speed.y)
    }

    @objc private func tick(_ link: CADisplayLink) {
        onFrame?(link.timestamp, size)
    }

    @objc private func touch() {
        onTouch?()
    }

    @objc private func drag(_ pan: UIPanGestureRecognizer) {
        guard let width = window?.bounds.width else { return }
        let step = pan.translation(in: self).x / width
        pan.setTranslation(.zero, in: self)
        let isOver = pan.state == .ended || pan.state == .cancelled
        onDrag?(step, isOver ? pan.velocity(in: self).x / width : nil)
    }
}
