import Foundation

/// Rapprochement des noms d'arrêt et de destination : les règles de `DirectionMatching` (module partagé, que
/// l'extension ne lie pas). Accents, ponctuation et abréviations ne séparent pas deux noms.
enum WidgetDirectionMatching {
    private static let aliases = ["st": "saint", "ste": "sainte"]
    private static let prefixLength = 8

    /// Mots du nom, en minuscules sans accents (« Hôp. Feyzin » → ["hop", "feyzin"]).
    static func tokens(_ name: String) -> [String] {
        let folded = name.folding(options: [.diacriticInsensitive, .caseInsensitive], locale: Locale(identifier: "fr_FR")).lowercased()
        var result: [String] = []
        var current = ""
        for character in folded {
            if character.isASCII && (character.isLetter || character.isNumber) {
                current.append(character)
            } else if !current.isEmpty {
                result.append(current)
                current = ""
            }
        }
        if !current.isEmpty { result.append(current) }
        return result.map { aliases[$0] ?? $0 }
    }

    /// Un mot en abrège un autre s'il en est le début, d'au moins `letters` lettres (« hop » / « hopital »).
    private static func abbreviates(_ x: String, _ y: String, letters: Int) -> Bool {
        x == y || (min(x.count, y.count) >= letters && (x.hasPrefix(y) || y.hasPrefix(x)))
    }

    /// Mot à mot, l'un abrège l'autre. Une initiale suffit si le dernier mot est le même : « G.Berger » / « Gaston Berger ».
    private static func sameWords(_ a: [String], _ b: [String]) -> Bool {
        let letters = a.last == b.last ? 1 : 2
        return a.count == b.count && zip(a, b).allSatisfy { abbreviates($0, $1, letters: letters) }
    }

    /// Les mots de `short` sont tous dans `long`, dans le même ordre et à partir du même début.
    private static func skipsWords(_ short: [String], _ long: [String]) -> Bool {
        var rest = long[...]
        return short.first == long.first && short.allSatisfy { word in
            guard let found = rest.firstIndex(of: word) else { return false }
            rest = rest[(found + 1)...]
            return true
        }
    }

    /// Les deux noms se lisent pareil : pour reconnaître un arrêt.
    static func sameName(_ a: String, _ b: String) -> Bool { sameWords(tokens(a), tokens(b)) }

    /// Les deux noms désignent le même bout de ligne : trop large pour un arrêt, tous ceux d'une commune commencent par son nom.
    static func namesMatch(_ a: String, _ b: String) -> Bool {
        let words = [tokens(a), tokens(b)].sorted { $0.count < $1.count }
        let short = words[0], long = words[1]
        if short.isEmpty { return false }
        if sameWords(short, long) || skipsWords(short, long) { return true }
        let starts = words.map { $0.joined().prefix(prefixLength) }
        return starts[0] == starts[1] && starts[0].count == prefixLength
    }
}

/// Prochains passages d'un quai pour une ligne et un sens, depuis le relais `/passages`.
enum PassagesService {
    private struct Response: Decodable {
        let values: [Value]
    }

    private struct Value: Decodable {
        let ligne: String
        let direction: String
        let heurepassage: String
        let type: String
    }

    struct Result {
        let departures: [WidgetDeparture]
        let fetchedAt: Date
        /// Dernier chargement réussi, faute de réseau.
        let stale: Bool
        /// Tout ou partie des passages vient des fiches horaires théoriques (le direct n'annonçait plus rien).
        let theoretical: Bool
    }

    private static let apiFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd HH:mm:ss"
        f.locale = Locale(identifier: "en_US_POSIX")
        f.timeZone = TimeZone(identifier: "Europe/Paris")
        return f
    }()

    /// Fenêtre des passages gardés : de trente secondes avant maintenant à deux heures.
    private static let pastTolerance: TimeInterval = 30
    private static let horizon: TimeInterval = 2 * 3600
    private static let staleMaxAge: TimeInterval = 90 * 60
    private static let keptCount = 6
    /// Un passage théorique n'est ajouté qu'au-delà de ce délai après le dernier passage annoncé en direct.
    private static let theoreticalGap: TimeInterval = 5 * 60

    static func departures(for stop: WidgetStop, now: Date = Date()) async -> Result? {
        let lineKey = WidgetLinePalette.key(for: stop.line)
        let cacheKey = "passages.\(stop.stopId).\(lineKey).\(WidgetDirectionMatching.tokens(stop.direction).joined())"
        do {
            let announced = try await WidgetNetwork.json(Response.self, from: "\(ProxyEndpoint.baseURL)/passages?id=\(stop.stopId)").values
                .filter { WidgetLinePalette.key(for: $0.ligne) == lineKey }
            let destinations = await TimetableService.sameWay(Set(announced.map(\.direction)), from: stop)
            var seen = Set<Date>()
            let departures = announced
                .compactMap { value -> WidgetDeparture? in
                    guard destinations.contains(value.direction),
                          let time = apiFormatter.date(from: value.heurepassage),
                          time >= now.addingTimeInterval(-pastTolerance),
                          time <= now.addingTimeInterval(horizon),
                          seen.insert(time).inserted else { return nil }
                    return WidgetDeparture(time: time, realTime: value.type == "E")
                }
                .sorted { $0.time < $1.time }
                .prefix(keptCount)
            let kept = await completed(Array(departures), for: stop, now: now)
            WidgetStore.cache(kept.departures, key: cacheKey)
            return Result(departures: kept.departures, fetchedAt: now, stale: false, theoretical: kept.theoretical)
        } catch {
            AppLogger.debug("Passages de l'arrêt \(stop.stopId) injoignables : \(error.localizedDescription)", category: .widget)
            guard let cached = WidgetStore.cached([WidgetDeparture].self, key: cacheKey, maxAge: staleMaxAge) else {
                // Sans réseau vers le direct, les fiches horaires (souvent déjà en cache) donnent au moins l'horaire prévu.
                let planned = await TimetableService.departures(for: stop, after: now, limit: keptCount)
                guard !planned.isEmpty else { return nil }
                return Result(departures: planned, fetchedAt: now, stale: true, theoretical: true)
            }
            let remaining = cached.value.filter { $0.time >= now.addingTimeInterval(-pastTolerance) }
            guard !remaining.isEmpty else { return nil }
            return Result(departures: remaining, fetchedAt: cached.savedAt, stale: true, theoretical: !remaining.contains(where: \.realTime))
        }
    }

    /// Quand le direct annonce moins de deux passages, la suite vient des fiches horaires : le widget
    /// montre toujours les prochains départs, jusqu'à ceux du lendemain.
    private static func completed(_ live: [WidgetDeparture], for stop: WidgetStop, now: Date) async -> (departures: [WidgetDeparture], theoretical: Bool) {
        guard live.count < 2 else { return (live, false) }
        let after = live.last.map { $0.time.addingTimeInterval(theoreticalGap) } ?? now
        let planned = await TimetableService.departures(for: stop, after: after, limit: keptCount - live.count)
        guard !planned.isEmpty else { return (live, false) }
        return (live + planned, true)
    }
}
