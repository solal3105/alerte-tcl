import Foundation

extension Date {
    /// Cet instant comme le lit le module partagé : en millisecondes depuis 1970.
    var epochMs: Int64 { Int64(timeIntervalSince1970 * 1000) }
}
