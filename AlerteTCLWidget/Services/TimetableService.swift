import Foundation

/// Fiches horaires théoriques (GTFS SYTRAL découpé chaque nuit, relayé sous `/horaires/…`), pour
/// donner les prochains passages quand le direct n'en annonce plus : fin de service, nuit, ou lendemain.
///
/// Lecture minimale du format 1 (voir horaires/README.md), l'extension ne liant pas le module Kotlin.
enum TimetableService {
    private struct Index: Decodable {
        struct Line: Decodable {
            struct Direction: Decodable {
                let dir: String
                let headsign: String
            }
            let key: String
            let directions: [Direction]
        }
        let lines: [Line]
    }

    private struct LineTimetable: Codable {
        struct Stop: Codable {
            let id: Int
            let name: String
        }
        struct Trip: Codable {
            let p: Int
            let s: Int
            let t: [Int]
        }
        let validFrom: String
        let validTo: String
        let stops: [Stop]
        let patterns: [[Int]]
        let services: [[Int]]
        let trips: [Trip]
    }

    private static let minutesPerDay = 1440
    /// Avant 4 h du matin, on est encore sur la journée de service de la veille.
    private static let serviceDayStartHour = 4
    private static let indexMaxAge: TimeInterval = 6 * 3600
    private static let fileMaxAge: TimeInterval = 12 * 3600
    /// Journées de service explorées à partir de la courante (le lendemain, puis le surlendemain).
    private static let daysSearched = 3

    private static var calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/Paris") ?? .current
        return calendar
    }()

    /// Les prochains passages théoriques à ce quai pour la ligne et le sens, après `after`, sur trois journées de service.
    static func departures(for stop: WidgetStop, after: Date, limit: Int) async -> [WidgetDeparture] {
        guard let timetable = await timetable(for: stop) else { return [] }
        let stopIndexes = stopIndexes(in: timetable, stop: stop)
        guard !stopIndexes.isEmpty else { return [] }
        var result: [WidgetDeparture] = []
        var serviceDay = serviceDate(of: after)
        for _ in 0..<daysSearched {
            guard let dayStart = calendar.date(from: calendar.dateComponents([.year, .month, .day], from: serviceDay)) else { break }
            let minutes = departureMinutes(in: timetable, stopIndexes: stopIndexes, serviceDay: serviceDay)
            for minute in minutes {
                let time = dayStart.addingTimeInterval(TimeInterval(minute * 60))
                if time > after { result.append(WidgetDeparture(time: time, realTime: false)) }
                if result.count >= limit { return result }
            }
            guard let next = calendar.date(byAdding: .day, value: 1, to: serviceDay) else { break }
            serviceDay = next
        }
        return result
    }

    /// Les `destinations` annoncées au quai qui sont dans le sens du widget : son terminus et, d'après la fiche horaire, ceux des courses qui
    /// s'arrêtent avant (tous les T4 vers La Doua le week-end). La fiche n'est lue que s'il y en a d'autres que le terminus.
    static func sameWay(_ destinations: Set<String>, from stop: WidgetStop) async -> Set<String> {
        let known = destinations.filter { WidgetDirectionMatching.namesMatch($0, stop.direction) }
        let others = destinations.subtracting(known)
        guard !others.isEmpty, let timetable = await timetable(for: stop) else { return known }
        let reached = ends(in: timetable, from: stop)
        return known.union(others.filter { other in reached.contains { WidgetDirectionMatching.sameName($0, other) } })
    }

    // MARK: - Chargement

    /// La fiche du sens : celui que nomme le widget, sinon celui de son quai. À un quai qui sert les deux (le Navigône à Terrasses
    /// Presqu'Île), celui dont une course en repart pour aller là où va le widget ; mieux vaut aucun horaire que ceux de l'autre sens.
    private static func timetable(for stop: WidgetStop) async -> LineTimetable? {
        guard let index = await index() else { return nil }
        let key = WidgetLinePalette.key(for: stop.line)
        guard let line = index.lines.first(where: { $0.key == key }) else { return nil }
        let named = line.directions.filter { WidgetDirectionMatching.namesMatch($0.headsign, stop.direction) }
        if named.count == 1 { return await lineFile(key: key, dir: named[0].dir) }
        var timetables: [LineTimetable] = []
        for direction in line.directions {
            if let timetable = await lineFile(key: key, dir: direction.dir) { timetables.append(timetable) }
        }
        let serving = timetables.filter { timetable in timetable.stops.contains { $0.id == stop.stopId } }
        if serving.count == 1 { return serving[0] }
        let candidates = serving.isEmpty ? timetables : serving
        func going(_ isDirection: (String, String) -> Bool) -> LineTimetable? {
            candidates.first { ends(in: $0, from: stop).contains { isDirection($0, stop.direction) } }
        }
        return going(WidgetDirectionMatching.sameName) ?? going(WidgetDirectionMatching.namesMatch)
    }

    private static func index() async -> Index? {
        let key = "horaires.index"
        if let cached = WidgetStore.cached(Data.self, key: key, maxAge: indexMaxAge) {
            return try? JSONDecoder().decode(Index.self, from: cached.value)
        }
        guard let url = URL(string: "\(ProxyEndpoint.baseURL)/horaires/index.json"),
              let data = try? await WidgetNetwork.data(from: url),
              let index = try? JSONDecoder().decode(Index.self, from: data) else { return nil }
        WidgetStore.cache(data, key: key)
        return index
    }

    private static func lineFile(key: String, dir: String) async -> LineTimetable? {
        let cacheKey = "horaires.\(key).\(dir)"
        if let cached = WidgetStore.cached(Data.self, key: cacheKey, maxAge: fileMaxAge) {
            return try? JSONDecoder().decode(LineTimetable.self, from: cached.value)
        }
        guard let url = URL(string: "\(ProxyEndpoint.baseURL)/horaires/lignes/\(key)/\(dir).json"),
              let data = try? await WidgetNetwork.data(from: url),
              let timetable = try? JSONDecoder().decode(LineTimetable.self, from: data) else { return nil }
        WidgetStore.cache(data, key: cacheKey)
        return timetable
    }

    // MARK: - Lecture de la fiche

    /// Les quais de la fiche pour cet arrêt : par identifiant, sinon par nom.
    private static func stopIndexes(in timetable: LineTimetable, stop: WidgetStop) -> [Int] {
        let byId = timetable.stops.indices.filter { timetable.stops[$0].id == stop.stopId }
        if !byId.isEmpty { return byId }
        return timetable.stops.indices.filter { WidgetDirectionMatching.sameName(timetable.stops[$0].name, stop.stopName) }
    }

    /// Où finissent les courses de cette fiche qui repartent de l'arrêt.
    private static func ends(in timetable: LineTimetable, from stop: WidgetStop) -> [String] {
        let here = Set(stopIndexes(in: timetable, stop: stop))
        return timetable.patterns.compactMap { pattern in
            guard let last = pattern.last, pattern.dropLast().contains(where: here.contains) else { return nil }
            return timetable.stops[last].name
        }
    }

    /// Minutes de départ (depuis minuit de la journée de service) des courses qui partent de ces quais ce jour-là, triées.
    private static func departureMinutes(in timetable: LineTimetable, stopIndexes: [Int], serviceDay: Date) -> [Int] {
        guard let validFrom = FeedDate.day(timetable.validFrom),
              let validTo = FeedDate.day(timetable.validTo),
              let offset = calendar.dateComponents([.day], from: validFrom, to: serviceDay).day,
              offset >= 0, serviceDay <= validTo else { return [] }
        let active = Set(timetable.services.indices.filter { timetable.services[$0].contains(offset) })
        guard !active.isEmpty else { return [] }
        let wanted = Set(stopIndexes)
        var minutes: [Int] = []
        for trip in timetable.trips where active.contains(trip.s) {
            guard trip.p < timetable.patterns.count else { continue }
            let pattern = timetable.patterns[trip.p]
            for (position, stopIndex) in pattern.enumerated() where wanted.contains(stopIndex) {
                // Le dernier arrêt d'une course est une arrivée, pas un départ.
                guard position < pattern.count - 1, position < trip.t.count else { continue }
                minutes.append(trip.t[position])
            }
        }
        return minutes.sorted()
    }

    /// Journée de service d'une date : la veille avant 4 h du matin (passages de nuit rattachés à la veille).
    private static func serviceDate(of date: Date) -> Date {
        let hour = calendar.component(.hour, from: date)
        let day = calendar.startOfDay(for: date)
        guard hour < serviceDayStartHour, let previous = calendar.date(byAdding: .day, value: -1, to: day) else { return day }
        return previous
    }
}
