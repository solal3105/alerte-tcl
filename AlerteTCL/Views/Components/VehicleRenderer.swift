import Metal
import Shared
import UIKit

/// Peint un véhicule avec Metal : le module partagé dit quoi dessiner et dans quel ordre (`Frame`), et fournit les
/// programmes (`VehicleShader`). Parité Android VehicleRenderer.
///
/// L'image se peint d'abord sur une toile à quatre points par pixel, puis se réduit et passe à l'écran, l'opacité comprise.
final class VehicleRenderer {
    private let device: MTLDevice
    private let queue: MTLCommandQueue
    private let layer: CAMetalLayer
    /// Les réglages de chaque `DrawState`, dans leur ordre.
    private let settings: [Settings]
    private let finish: MTLRenderPipelineState
    private let model: Geometry
    private let lids: Geometry
    private var mouth: Geometry
    private var mouthVersion: Int32 = -1
    private let lightMap: MTLTexture
    private let images: [ModelImage: MTLTexture]
    private var canvas: Canvas?

    init(model source: Model3D, mouthIndices: KotlinByteArray, layer: CAMetalLayer) throws {
        guard let device = layer.device, let queue = device.makeCommandQueue() else { throw Failure.device }
        self.device = device
        self.queue = queue
        self.layer = layer
        let library = try device.makeLibrary(source: VehicleShader.shared.metal, options: nil)
        let solid = try Self.pipeline(library, "vehicle", on: device)
        let hidden = try Self.pipeline(library, "vehicle", on: device, writesColor: false)
        let blended = try Self.pipeline(library, "vehicle", on: device, isBlended: true)
        let shadow = try Self.pipeline(library, "shadow", on: device, isBlended: true)
        settings = try DrawState.entries.map { state in
            let pipeline = state == .shadow ? shadow : state.isBlended ? blended : state.writesColor ? solid : hidden
            return try Settings(state: state, pipeline: pipeline, device: device)
        }
        finish = try Self.pipeline(library, "finish", on: device, isForScreen: true)
        model = try Geometry(vertices: source.vertices, indices: source.indices, device: device)
        lids = try Geometry(vertices: LidMesh.shared.vertices, indices: LidMesh.shared.indices, device: device)
        mouth = try Geometry(vertices: nil, indices: mouthIndices, device: device)
        lightMap = try Self.lightMap(of: source, device: device)
        var images: [ModelImage: MTLTexture] = [:]
        for kind in ModelImage.entries {
            let isShadow = kind == .frontShadow || kind == .rearShadow
            images[kind] = try Self.texture(source.image(kind: kind), hasMipmaps: !isShadow, device: device, queue: queue)
        }
        self.images = images
    }

    /// Peint l'image et l'envoie à l'écran. Rend `false` si l'écran n'en prend pas ; sinon `onShown` est appelé, sur
    /// l'interface, quand elle est prête.
    func draw(_ frame: Frame, width: Int, height: Int, onShown: (() -> Void)?) throws -> Bool {
        let canvas = try canvas(width: width, height: height)
        guard let uniforms = device.makeBuffer(MetalData.shared.uniforms(frame: frame)), let commands = queue.makeCommandBuffer() else {
            throw Failure.memory
        }
        if frame.mouthVersion != mouthVersion {
            mouth.vertices = device.makeBuffer(MetalData.shared.bytes(source: frame.mouth))
            mouthVersion = frame.mouthVersion
        }
        guard let painting = commands.makeRenderCommandEncoder(descriptor: canvas.pass) else { throw Failure.memory }
        for index in [1, 2] {
            painting.setVertexBuffer(uniforms, offset: 0, index: index)
            painting.setFragmentBuffer(uniforms, offset: 0, index: index)
        }
        drawVehicle(frame, with: painting)
        drawShadow(frame, with: painting)
        painting.endEncoding()

        guard let drawable = layer.nextDrawable() else { return false }
        let pass = MTLRenderPassDescriptor()
        pass.colorAttachments[0].texture = drawable.texture
        pass.colorAttachments[0].loadAction = .dontCare
        guard let finishing = commands.makeRenderCommandEncoder(descriptor: pass) else { throw Failure.memory }
        finishing.setRenderPipelineState(finish)
        finishing.setFragmentTexture(canvas.image, index: 0)
        finishing.drawPrimitives(type: .triangleStrip, vertexStart: 0, vertexCount: 4)
        finishing.endEncoding()
        commands.present(drawable)
        if let onShown { commands.addCompletedHandler { _ in DispatchQueue.main.async(execute: onShown) } }
        commands.commit()
        return true
    }

    private func drawVehicle(_ frame: Frame, with encoder: MTLRenderCommandEncoder) {
        encoder.setStencilReferenceValue(1)
        encoder.setFragmentTexture(lightMap, index: 0)
        encoder.setFragmentTexture(images[.paint], index: 1)
        encoder.setFragmentTexture(images[.front], index: 2)
        for (rank, draw) in frame.draws.enumerated() {
            bindBlock(of: frame, rank: rank, with: encoder)
            settings[Int(draw.state.ordinal)].apply(to: encoder)
            encoder.setDepthBias(0, slopeScale: draw.depthOffset, clamp: 0)
            if let image = draw.image { encoder.setFragmentTexture(images[image], index: 2) }
            let geometry = draw.mesh == .model ? model : draw.mesh == .lids ? lids : mouth
            encoder.setVertexBuffer(geometry.vertices, offset: 0, index: 0)
            encoder.drawIndexedPrimitives(
                type: .triangle, indexCount: Int(draw.count), indexType: .uint16, indexBuffer: geometry.indices,
                indexBufferOffset: Int(draw.start) * MemoryLayout<UInt16>.size
            )
        }
    }

    private func drawShadow(_ frame: Frame, with encoder: MTLRenderCommandEncoder) {
        bindBlock(of: frame, rank: frame.draws.count, with: encoder)
        settings[Int(DrawState.shadow.ordinal)].apply(to: encoder)
        encoder.setDepthBias(0, slopeScale: 0, clamp: 0)
        encoder.setFragmentTexture(images[.frontShadow], index: 0)
        encoder.setFragmentTexture(images[.rearShadow], index: 1)
        encoder.drawPrimitives(type: .triangleStrip, vertexStart: 0, vertexCount: 4)
    }

    private func bindBlock(of frame: Frame, rank: Int, with encoder: MTLRenderCommandEncoder) {
        let offset = Int(frame.blockOf(draw: Int32(rank))) * MemoryLayout<Float>.size
        encoder.setVertexBufferOffset(offset, index: 2)
        encoder.setFragmentBufferOffset(offset, index: 2)
    }

    private func canvas(width: Int, height: Int) throws -> Canvas {
        if let canvas, canvas.image.width == width, canvas.image.height == height { return canvas }
        let new = try Canvas(width: width, height: height, device: device)
        canvas = new
        return new
    }
}

// MARK: - Ce que la carte graphique garde

extension VehicleRenderer {
    enum Failure: Error { case device, memory, image }

    private static let colorFormat = MTLPixelFormat.rgba8Unorm_srgb
    private static let depthFormat = MTLPixelFormat.depth32Float_stencil8

    /// La toile : ce qu'on y peint a quatre points par pixel, puis se réduit dans une image.
    private struct Canvas {
        let image: MTLTexture
        let pass = MTLRenderPassDescriptor()

        init(width: Int, height: Int, device: MTLDevice) throws {
            func texture(_ format: MTLPixelFormat, isPainted: Bool) throws -> MTLTexture {
                let descriptor = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: format, width: width, height: height, mipmapped: false)
                descriptor.usage = isPainted ? .renderTarget : [.renderTarget, .shaderRead]
                descriptor.storageMode = .private
                if isPainted {
                    descriptor.textureType = .type2DMultisample
                    descriptor.sampleCount = 4
                    // Elle ne sert que le temps de la peindre : le téléphone n'a pas à la recopier en mémoire
                    #if !targetEnvironment(simulator)
                    descriptor.storageMode = .memoryless
                    #endif
                }
                guard let texture = device.makeTexture(descriptor: descriptor) else { throw Failure.memory }
                return texture
            }
            image = try texture(VehicleRenderer.colorFormat, isPainted: false)
            pass.colorAttachments[0].texture = try texture(VehicleRenderer.colorFormat, isPainted: true)
            pass.colorAttachments[0].resolveTexture = image
            pass.colorAttachments[0].loadAction = .clear
            // Tout à zéro : transparente, alors que Metal part d'un noir opaque
            pass.colorAttachments[0].clearColor = MTLClearColor()
            pass.colorAttachments[0].storeAction = .multisampleResolve
            let depth = try texture(VehicleRenderer.depthFormat, isPainted: true)
            pass.depthAttachment.texture = depth
            pass.depthAttachment.loadAction = .clear
            pass.depthAttachment.storeAction = .dontCare
            pass.stencilAttachment.texture = depth
            pass.stencilAttachment.loadAction = .clear
            pass.stencilAttachment.storeAction = .dontCare
        }
    }

    /// Des sommets et leurs triangles ; ceux de la bouche changent quand elle bouge.
    private struct Geometry {
        var vertices: MTLBuffer?
        let indices: MTLBuffer

        init(vertices: KotlinByteArray?, indices: KotlinByteArray, device: MTLDevice) throws {
            self.vertices = vertices.flatMap { device.makeBuffer(MetalData.shared.bytes(source: $0)) }
            guard let buffer = device.makeBuffer(MetalData.shared.bytes(source: indices)) else { throw Failure.memory }
            self.indices = buffer
        }
    }

    /// Un `DrawState`, tel que Metal l'entend.
    private struct Settings {
        private let pipeline: MTLRenderPipelineState
        private let depth: MTLDepthStencilState
        private let culling: MTLCullMode
        private let winding: MTLWinding

        init(state: DrawState, pipeline: MTLRenderPipelineState, device: MTLDevice) throws {
            self.pipeline = pipeline
            culling = state.faces == .both ? .none : state.faces == .back ? .front : .back
            winding = state.isMirrored ? .clockwise : .counterClockwise
            let descriptor = MTLDepthStencilDescriptor()
            descriptor.depthCompareFunction = state.ignoresDepth ? .always : .less
            descriptor.isDepthWriteEnabled = state.writesDepth
            if state.stencil != Stencil.none {
                let stencil = MTLStencilDescriptor()
                stencil.stencilCompareFunction = state.stencil == .mark ? .always : .equal
                stencil.depthStencilPassOperation = state.stencil == .mark ? .replace : .keep
                descriptor.frontFaceStencil = stencil
                descriptor.backFaceStencil = stencil
            }
            guard let depth = device.makeDepthStencilState(descriptor: descriptor) else { throw Failure.memory }
            self.depth = depth
        }

        func apply(to encoder: MTLRenderCommandEncoder) {
            encoder.setRenderPipelineState(pipeline)
            encoder.setDepthStencilState(depth)
            encoder.setCullMode(culling)
            encoder.setFrontFacing(winding)
        }
    }

    /// Le programme `name`, prêt à peindre sur la toile, ou à la passer à l'écran.
    private static func pipeline(
        _ library: MTLLibrary, _ name: String, on device: MTLDevice,
        writesColor: Bool = true, isBlended: Bool = false, isForScreen: Bool = false
    ) throws -> MTLRenderPipelineState {
        let descriptor = MTLRenderPipelineDescriptor()
        descriptor.vertexFunction = library.makeFunction(name: "\(name)Vertex")
        descriptor.fragmentFunction = library.makeFunction(name: "\(name)Fragment")
        if name == "vehicle" { descriptor.vertexDescriptor = vertexLayout }
        guard let color = descriptor.colorAttachments[0] else { throw Failure.device }
        color.pixelFormat = isForScreen ? .bgra8Unorm : colorFormat
        color.writeMask = writesColor ? .all : []
        color.isBlendingEnabled = isBlended
        color.destinationRGBBlendFactor = .oneMinusSourceAlpha
        color.destinationAlphaBlendFactor = .oneMinusSourceAlpha
        if !isForScreen {
            descriptor.rasterSampleCount = 4
            descriptor.depthAttachmentPixelFormat = depthFormat
            descriptor.stencilAttachmentPixelFormat = depthFormat
        }
        return try device.makeRenderPipelineState(descriptor: descriptor)
    }

    private static var vertexLayout: MTLVertexDescriptor {
        let layout = MTLVertexDescriptor()
        layout.layouts[0].stride = Int(VertexFormat.shared.STRIDE)
        for (index, attribute) in VehicleShader.shared.attributes.enumerated() {
            layout.attributes[index].offset = Int(attribute.offset)
            switch attribute.kind {
            case .signedTenBits: layout.attributes[index].format = .int1010102Normalized
            case .unsignedTenBits: layout.attributes[index].format = .uint1010102Normalized
            case .unsignedByte: layout.attributes[index].format = .uchar3Normalized
            default: layout.attributes[index].format = attribute.size == 2 ? .ushort2Normalized : .ushort3Normalized
            }
        }
        return layout
    }

    private static func lightMap(of model: Model3D, device: MTLDevice) throws -> MTLTexture {
        let width = Int(model.lightMapWidth), height = Int(model.lightMapHeight)
        let descriptor = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: .rgba16Float, width: width, height: height, mipmapped: false)
        guard let texture = device.makeTexture(descriptor: descriptor) else { throw Failure.memory }
        (MetalData.shared.bytes(source: model.lightMap) as NSData).fill(texture, rowBytes: width * 8)
        return texture
    }

    /// Une image du modèle ; celles qu'il n'a pas sont transparentes.
    private static func texture(_ file: KotlinByteArray?, hasMipmaps: Bool, device: MTLDevice, queue: MTLCommandQueue) throws -> MTLTexture {
        var width = 1, height = 1
        var pixels = NSMutableData(length: 4)
        if let file {
            guard let image = UIImage(data: MetalData.shared.bytes(source: file))?.cgImage else { throw Failure.image }
            (width, height) = (image.width, image.height)
            pixels = NSMutableData(length: width * height * 4)
            // Dans l'espace de couleurs de l'image elle-même : ses octets arrivent tels quels à la carte graphique
            guard let context = CGContext(
                data: pixels?.mutableBytes, width: width, height: height, bitsPerComponent: 8, bytesPerRow: width * 4,
                space: image.colorSpace ?? CGColorSpaceCreateDeviceRGB(), bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
            ) else { throw Failure.image }
            context.draw(image, in: CGRect(x: 0, y: 0, width: width, height: height))
        }
        let descriptor = MTLTextureDescriptor.texture2DDescriptor(pixelFormat: .rgba8Unorm, width: width, height: height, mipmapped: hasMipmaps)
        descriptor.usage = [.shaderRead, .renderTarget]
        guard let pixels, let texture = device.makeTexture(descriptor: descriptor) else { throw Failure.memory }
        pixels.fill(texture, rowBytes: width * 4)
        if texture.mipmapLevelCount > 1, let commands = queue.makeCommandBuffer(), let copy = commands.makeBlitCommandEncoder() {
            copy.generateMipmaps(for: texture)
            copy.endEncoding()
            commands.commit()
        }
        return texture
    }
}

private extension NSData {
    func fill(_ texture: MTLTexture, rowBytes: Int) {
        texture.replace(region: MTLRegionMake2D(0, 0, texture.width, texture.height), mipmapLevel: 0, withBytes: bytes, bytesPerRow: rowBytes)
    }
}

private extension MTLDevice {
    func makeBuffer(_ data: Data) -> MTLBuffer? {
        data.withUnsafeBytes { bytes in bytes.baseAddress.flatMap { makeBuffer(bytes: $0, length: bytes.count) } }
    }
}
