import Shared
import SwiftUI
import UIKit

/// Une image de la page « À propos », rangée avec l'application (dossier `apropos/`) et lue hors du fil de l'interface.
struct AboutPicture: View {
    let image: AboutImage
    /// Un signe n'est qu'une forme, que la page colore.
    var isSign = false
    @State private var picture: UIImage?

    var body: some View {
        ZStack {
            if let picture {
                Image(uiImage: picture)
                    .renderingMode(isSign ? .template : .original)
                    .resizable()
            } else {
                Color.clear
            }
        }
        .task(id: image) { picture = await image.load() }
    }
}

extension AboutImage {
    func load() async -> UIImage? {
        guard let url = Bundle.main.url(forResource: file, withExtension: nil, subdirectory: "apropos"),
              let image = UIImage(contentsOfFile: url.path)
        else { return nil }
        return await image.byPreparingForDisplay()
    }
}

extension Path {
    /// Le tracé qui relie ces points, dont l'unité mesure `scale`.
    init(_ points: [DrawnPoint], scale: Double = 1) {
        self.init()
        addLines(points.map { CGPoint(x: $0.x * scale, y: $0.y * scale) })
    }
}
