import Metal
import Shared
import SwiftUI

/// Le véhicule d'une fiche : son dessin d'abord puis, dès qu'il est prêt, le même en 3D exactement à sa place. Il salue,
/// tourne sous le doigt et réagit quand on le touche ; sa girouette porte la ligne et la destination. La vue prend toute
/// la largeur et dépasse vers le haut, pour qu'il puisse sauter. Décoratif : le texte de la fiche dit la même chose
/// (parité Android LiveVehicleView).
struct LiveVehicleView: View {
    let model: VehicleModel
    let line: String
    let destination: String?

    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var isShown = false

    var body: some View {
        let scale = CGFloat(VehicleDrawing.Place.sheet.scale)
        VehicleIllustration(model: model, place: .sheet)
            .opacity(isShown ? 0 : 1)
            .frame(maxWidth: .infinity)
            .overlay(alignment: .bottom) {
                LiveVehicleCanvas(
                    model: model, line: line, destination: destination, isStill: reduceMotion,
                    light: colorScheme == .dark ? .night : .day, onShown: { isShown = true }
                )
                .frame(height: VehicleDrawing.shared.LIVE_HEIGHT * scale)
                .offset(y: VehicleDrawing.shared.GROUND * scale)
                .accessibilityHidden(true)
            }
    }
}

private struct LiveVehicleCanvas: UIViewRepresentable {
    let model: VehicleModel
    let line: String
    let destination: String?
    let isStill: Bool
    let light: StageLight
    let onShown: () -> Void

    func makeUIView(context: Context) -> LiveVehicleCanvasView {
        let view = LiveVehicleCanvasView()
        view.stage = VehicleStage(
            model: model, line: line, destination: destination, isStill: isStill, light: light, layer: view.metalLayer,
            onShown: onShown
        )
        return view
    }

    func updateUIView(_ view: LiveVehicleCanvasView, context: Context) {
        view.stage?.setLight(light)
    }
}

/// La toile transparente du véhicule, redessinée au rythme de l'écran tant qu'elle y est, et les gestes du doigt.
private final class LiveVehicleCanvasView: UIView, UIGestureRecognizerDelegate {
    var stage: VehicleStage?
    private var link: CADisplayLink?

    override class var layerClass: AnyClass { CAMetalLayer.self }
    var metalLayer: CAMetalLayer { layer as? CAMetalLayer ?? CAMetalLayer() }

    override init(frame: CGRect) {
        super.init(frame: frame)
        isOpaque = false
        metalLayer.device = MTLCreateSystemDefaultDevice()
        metalLayer.pixelFormat = .bgra8Unorm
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
        metalLayer.drawableSize = CGSize(width: bounds.width * scale, height: bounds.height * scale)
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

    /// Le haut de la toile n'est là que pour les sauts : il laisse passer le doigt.
    override func point(inside point: CGPoint, with event: UIEvent?) -> Bool {
        let place = VehicleDrawing.Place.sheet
        let touchable = VehicleDrawing.shared.GROUND * Double(place.scale) + Double(place.height)
        return bounds.contains(point) && point.y > bounds.height - touchable
    }

    /// Le doigt qui part vers le haut ou vers le bas fait défiler la fiche.
    override func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
        guard let pan = recognizer as? UIPanGestureRecognizer else { return true }
        let speed = pan.velocity(in: self)
        return abs(speed.x) > abs(speed.y)
    }

    @objc private func tick(_ link: CADisplayLink) {
        stage?.draw(at: link.timestamp, width: Int(metalLayer.drawableSize.width), height: Int(metalLayer.drawableSize.height))
    }

    @objc private func touch() {
        stage?.act { $0.touch() }
    }

    @objc private func drag(_ pan: UIPanGestureRecognizer) {
        guard let width = window?.bounds.width else { return }
        let step = pan.translation(in: self).x / width
        let speed = pan.velocity(in: self).x / width
        pan.setTranslation(.zero, in: self)
        let isOver = pan.state == .ended || pan.state == .cancelled
        stage?.act { vehicle in
            vehicle.drag(share: step)
            if isOver { vehicle.letGo(speed: speed) }
        }
    }
}
