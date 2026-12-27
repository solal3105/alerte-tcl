import Foundation

/// Les dates que TCL et Grand Lyon écrivent en toutes lettres, à l'heure de Lyon. Un `DateFormatter` se prépare lentement et une réponse
/// en compte des centaines : ils ne se font qu'une fois. Membre de l'application et de l'extension widget.
enum FeedDate {
    private static let days = reader("yyyy-MM-dd")
    private static let moments = ["yyyy-MM-dd'T'HH:mm:ssZ", "yyyy-MM-dd'T'HH:mm:ss", "yyyy-MM-dd HH:mm:ss"].map(reader) + [days]

    /// Le début ou la fin d'une alerte : TCL les écrit de plusieurs façons.
    static func moment(_ text: String) -> Date? { moments.lazy.compactMap { $0.date(from: text) }.first }

    /// Un jour sans heure, comme le début d'un chantier.
    static func day(_ text: String) -> Date? { days.date(from: text) }

    private static func reader(_ format: String) -> DateFormatter {
        let reader = DateFormatter()
        reader.locale = Locale(identifier: "en_US_POSIX")
        reader.timeZone = TimeZone(identifier: "Europe/Paris")
        reader.dateFormat = format
        return reader
    }
}
