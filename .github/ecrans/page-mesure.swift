
// ---- Mesure de la page « À propos » : posée le temps d'un essai par poser-page-mesure.sh, jamais dans le dépôt ----

/// Ouvre l'onglet Info, descend puis remonte la page à vitesse constante, et écrit ce que chaque morceau coûte à l'interface.
@MainActor
final class PageMeter: NSObject {
    static let shared = PageMeter()
    nonisolated static let openTab = Notification.Name("mesure.onglet")
    nonisolated static let openQuestion = Notification.Name("mesure.question")
    /// « -tram immobile » : l'image du tram seulement, sans son film ; « -tram avant » : la vidéo ouverte par l'interface, comme avant.
    nonisolated static let isTramStill = UserDefaults.standard.string(forKey: "tram") == "immobile"
    nonisolated static let isOldFilm = UserDefaults.standard.string(forKey: "tram") == "avant"

    private var last: CFTimeInterval = 0
    private var gaps: [Double] = []
    private var waits: [String] = []
    private var stepStart: CFTimeInterval = 0
    private var scroll: UIScrollView?
    private var speed = 0.0
    private var target = 0.0

    func run() async {
        _ = Self.launch
        let link = CADisplayLink(target: self, selector: #selector(tick))
        link.add(to: .main, forMode: .common)
        try? await Task.sleep(for: .seconds(9))
        say("MESURE debut, tram \(UserDefaults.standard.string(forKey: "tram") ?? "film"), il est \(Date().formatted(.iso8601.time(includingFractionalSeconds: true)))")
        await step("l'onglet s'ouvre") {
            NotificationCenter.default.post(name: Self.openTab, object: 3)
            try? await Task.sleep(for: .seconds(2.5))
        }
        await step("haut de page, sans defiler") { try? await Task.sleep(for: .seconds(4)) }
        guard let page = Self.page() else { return say("MESURE page introuvable") }
        scroll = page
        let bottom = Double(page.contentSize.height + page.adjustedContentInset.bottom - page.bounds.height)
        say("MESURE page de \(Int(page.contentSize.height)) points, dont \(Int(bottom)) a defiler")
        // « -seules 1060_1612_2163 » : chaque affiche s'anime seule, sans défiler, à ces endroits de la page
        let alone = (UserDefaults.standard.string(forKey: "seules") ?? "").split(separator: "_").compactMap { Double($0) }
        for (rank, place) in alone.enumerated() {
            page.contentOffset.y = place
            await step("affiche \(rank + 1) seule, sans defiler") { try? await Task.sleep(for: .seconds(rank == 0 ? 5.2 : 2.8)) }
        }
        if !alone.isEmpty { return say("MESURE fin") }
        if UserDefaults.standard.bool(forKey: "ouverture") {
            for round in 1...2 {
                await go(to: 800, "descente \(round)")
                await go(to: 0, "remontee \(round)")
                await step("haut de page retrouve \(round)") { try? await Task.sleep(for: .seconds(1.5)) }
            }
            for round in 1...2 {
                NotificationCenter.default.post(name: Self.openTab, object: 0)
                try? await Task.sleep(for: .seconds(2))
                await step("retour sur l'onglet \(round)") {
                    NotificationCenter.default.post(name: Self.openTab, object: 3)
                    try? await Task.sleep(for: .seconds(2))
                }
            }
            say("MESURE fin")
            return link.invalidate()
        }
        for from in stride(from: 0.0, to: bottom, by: 400) { await go(to: min(bottom, from + 400), "descente") }
        await step("bas de page, sans defiler") { try? await Task.sleep(for: .seconds(6)) }
        for from in stride(from: bottom, to: 800, by: -800) { await go(to: max(800, from - 800), "remontee") }
        await go(to: 0, "remontee")
        await step("haut de page retrouve, sans defiler") { try? await Task.sleep(for: .seconds(3)) }
        await go(to: 800, "seconde descente")
        await go(to: 0, "seconde remontee")
        await step("vers Transport, puis retour") {
            for tab in [0, 3] {
                NotificationCenter.default.post(name: Self.openTab, object: tab)
                try? await Task.sleep(for: .seconds(2))
            }
        }
        page.contentOffset.y = 400
        try? await Task.sleep(for: .seconds(1))
        await step("deux questions ouvertes puis fermees") {
            for _ in 0..<4 {
                NotificationCenter.default.post(name: Self.openQuestion, object: nil)
                try? await Task.sleep(for: .seconds(0.6))
            }
        }
        if UserDefaults.standard.bool(forKey: "photos") {
            for rank in 0..<5 {
                page.contentOffset.y = max(0, bottom - 560 * Double(rank))
                try? await Task.sleep(for: .seconds(1))
                say("PHOTO \(rank)")
                try? await Task.sleep(for: .seconds(4))
            }
        }
        say("MESURE fin")
        link.invalidate()
    }

    private func go(to end: Double, _ way: String) async {
        guard let scroll else { return }
        let start = Double(scroll.contentOffset.y)
        target = end
        await step(String(format: "%@ %.0f a %.0f", way, start, end)) {
            speed = end > start ? 260 : -520
            while speed != 0 { try? await Task.sleep(for: .milliseconds(8)) }
        }
    }

    private func step(_ name: String, _ play: () async -> Void) async {
        gaps.removeAll(keepingCapacity: true)
        waits.removeAll()
        stepStart = CACurrentMediaTime()
        let (start, busy, interface) = (CACurrentMediaTime(), Self.processorTime(), Self.interfaceTime())
        await play()
        let time = CACurrentMediaTime() - start
        let (used, usedByAll) = (Self.interfaceTime() - interface, Self.processorTime() - busy)
        let sorted = gaps.sorted()
        guard !sorted.isEmpty else { return }
        say(String(
            format: "MESURE %@ : %.0f images/s, 95 %% sous %.0f ms, pire %.0f ms, interface %.2f ms par image (%.0f ms/s), tout %.2f ms par image" +
                (waits.isEmpty ? "" : ", attentes " + waits.joined(separator: " ; ")),
            name, Double(gaps.count) / time, sorted[min(sorted.count - 1, sorted.count * 95 / 100)], sorted[sorted.count - 1],
            used * 1000 / Double(gaps.count), used * 1000 / time, usedByAll * 1000 / Double(gaps.count)
        ))
    }

    @objc private func tick(_ link: CADisplayLink) {
        let now = CACurrentMediaTime()
        let gap = last > 0 ? now - last : 0
        last = now
        if gap > 0 { gaps.append(gap * 1000) }
        if gap > 0.03 { waits.append("\(Int(gap * 1000)) ms a \(Int((now - gap - stepStart) * 1000))") }
        guard speed != 0, let scroll else { return }
        let next = Double(scroll.contentOffset.y) + speed * gap
        let isThere = speed > 0 ? next >= target : next <= target
        scroll.contentOffset.y = isThere ? target : next
        if isThere { speed = 0 }
    }

    /// Ce que coûte un film à ouvrir, en millisecondes ; se dit de n'importe quel fil.
    nonisolated static func film(_ words: String, _ times: Double...) {
        fputs("FILM \(words) : " + times.map { String(format: "%.1f", $0 * 1000) }.joined(separator: ", ") + " ms\n", stderr)
    }

    private func say(_ line: String) { fputs(String(format: "%.1f s ", CACurrentMediaTime() - Self.launch) + line + "\n", stderr) }
    private static let launch = CACurrentMediaTime()

    /// La page : la plus haute des vues qui défilent à l'écran.
    private static func page() -> UIScrollView? {
        func all(_ view: UIView) -> [UIScrollView] { [view as? UIScrollView].compactMap { $0 } + view.subviews.flatMap(all) }
        return UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows).flatMap(all)
            .filter { $0.window != nil && $0.contentSize.height > 2000 }.max { $0.contentSize.height < $1.contentSize.height }
    }

    /// Le temps de processeur pris par toute l'application depuis son lancement, en secondes.
    private static func processorTime() -> Double {
        var usage = rusage()
        getrusage(RUSAGE_SELF, &usage)
        func seconds(_ time: timeval) -> Double { Double(time.tv_sec) + Double(time.tv_usec) / 1_000_000 }
        return seconds(usage.ru_utime) + seconds(usage.ru_stime)
    }

    /// Le temps de processeur pris par l'interface seule, en secondes ; à lire depuis elle.
    private static func interfaceTime() -> Double { Double(clock_gettime_nsec_np(CLOCK_THREAD_CPUTIME_ID)) / 1_000_000_000 }
}
