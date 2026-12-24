import Metal
import Shared
import SwiftUI

/// La toile transparente où un véhicule se peint en 3D tant qu'elle est à l'écran, au thème du téléphone. Il réagit quand on
/// le touche. Parité Android VehicleCanvas.
struct VehicleCanvas<Vehicle: LiveVehicle>: UIViewRepresentable {
    let state: VehicleCanvasState<Vehicle>
    /// Où le doigt peut le toucher, depuis le bas ; au-dessus, la toile n'est là que pour les sauts.
    var touchableHeight = CGFloat.infinity
    /// Le doigt glisse sur le côté : son avancée, puis sa vitesse quand il se lève, en parts de la largeur de l'écran.
    var onDrag: ((_ step: Double, _ speed: Double?) -> Void)?

    func makeUIView(context: Context) -> VehicleCanvasView {
        let view = VehicleCanvasView()
        state.open(on: view.metalLayer, light: light(context))
        view.onFrame = { [state] time, size in state.draw(at: time, size: size) }
        view.onTouch = { [state] in state.act { $0.touch() } }
        view.onDrag = onDrag
        view.touchableHeight = touchableHeight
        return view
    }

    func updateUIView(_ view: VehicleCanvasView, context: Context) {
        state.setLight(light(context))
    }

    private func light(_ context: Context) -> StageLight {
        context.environment.colorScheme == .dark ? .night : .day
    }
}

/// Un véhicule en 3D posé à la place de son dessin, qui réagit quand on le touche. Sa toile prend toute la largeur et
/// dépasse vers le haut, pour qu'il puisse sauter. Parité Android PlacedVehicle.
struct PlacedVehicle<Vehicle: LiveVehicle, Drawing: View>: View {
    let canvas: VehicleCanvasState<Vehicle>
    let place: VehicleDrawing.Place
    let onDrag: ((_ step: Double, _ speed: Double?) -> Void)?
    @ViewBuilder let drawing: Drawing

    var body: some View {
        let scale = CGFloat(place.scale)
        let ground = CGFloat(VehicleDrawing.shared.GROUND) * scale
        Color.clear
            .frame(height: CGFloat(place.height))
            .overlay(alignment: .bottom) { drawing }
            .overlay(alignment: .bottom) {
                VehicleCanvas(state: canvas, touchableHeight: ground + CGFloat(place.height), onDrag: onDrag)
                    .frame(height: CGFloat(VehicleDrawing.shared.LIVE_HEIGHT) * scale)
                    .offset(y: ground)
                    .accessibilityHidden(true)
            }
    }
}

/// Suit une toile : sa scène s'ouvre avec elle, et l'écran parle au véhicule par ici.
@MainActor
final class VehicleCanvasState<Vehicle: LiveVehicle>: ObservableObject {
    /// La 3D a peint sa première image.
    @Published private(set) var isShown = false
    /// Ce téléphone ne sait pas dessiner la 3D.
    @Published private(set) var hasFailed = false
    private let model: VehicleModel
    private let prepare: (Model3D) -> Vehicle
    private var stage: VehicleStage<Vehicle>?

    /// - Parameter prepare: fait le véhicule à partir de son modèle, hors du fil de l'interface.
    init(model: VehicleModel, prepare: @escaping (Model3D) -> Vehicle) {
        self.model = model
        self.prepare = prepare
    }

    func act(_ action: @escaping (Vehicle) -> Void) {
        stage?.act(action)
    }

    fileprivate func open(on layer: CAMetalLayer, light: StageLight) {
        stage = VehicleStage(
            model: model, light: light, layer: layer, prepare: prepare,
            onShown: { [weak self] in self?.isShown = true }, onFailure: { [weak self] in self?.hasFailed = true }
        )
    }

    fileprivate func setLight(_ light: StageLight) {
        stage?.setLight(light)
    }

    fileprivate func draw(at time: CFTimeInterval, size: CGSize) {
        stage?.draw(at: time, size: size)
    }
}

/// La vue Metal d'une toile : l'horloge de l'écran, sa taille en pixels et les gestes du doigt.
final class VehicleCanvasView: UIView, UIGestureRecognizerDelegate {
    var onFrame: ((CFTimeInterval, CGSize) -> Void)?
    var onTouch: (() -> Void)?
    var onDrag: ((Double, Double?) -> Void)?
    var touchableHeight = CGFloat.infinity
    private var link: CADisplayLink?

    override class var layerClass: AnyClass { CAMetalLayer.self }
    var metalLayer: CAMetalLayer { layer as? CAMetalLayer ?? CAMetalLayer() }

    override init(frame: CGRect) {
        super.init(frame: frame)
        isOpaque = false
        metalLayer.device = MTLCreateSystemDefaultDevice()
        metalLayer.pixelFormat = VehicleRenderer.screenFormat
        metalLayer.colorspace = CGColorSpace(name: CGColorSpace.sRGB)
        metalLayer.isOpaque = false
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
        metalLayer.contentsScale = scale
        metalLayer.drawableSize = CGSize(width: (bounds.width * scale).rounded(), height: (bounds.height * scale).rounded())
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
        return onDrag != nil && abs(speed.x) > abs(speed.y)
    }

    @objc private func tick(_ link: CADisplayLink) {
        onFrame?(link.timestamp, metalLayer.drawableSize)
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
