#!/usr/bin/env bash
# bash poser-page-mesure.sh <dossier du projet> : ajoute la mesure de la page « À propos », le temps d'un essai.
set -e
ICI=$(cd "$(dirname "$0")" && pwd); cd "$1"
grep -q PageMeter AlerteTCL/AlerteTCLApp.swift && { echo "déjà posée"; exit 0; }
cat "$ICI/page-mesure.swift" >> AlerteTCL/AlerteTCLApp.swift
python3 - <<'PY'
def change(path, *pairs):
    s = open(path, encoding="utf-8").read()
    for old, new in pairs:
        assert s.count(old) == 1, (path, s.count(old), old)
        s = s.replace(old, new)
    open(path, "w", encoding="utf-8").write(s)

change("AlerteTCL/AlerteTCLApp.swift", (
    "\n            screens\n",
    "\n            screens\n                .task { if CommandLine.arguments.contains(\"-mesure\") { await PageMeter.shared.run() } }\n"))
change("AlerteTCL/Views/ContentView.swift", (
    "        .onChange(of: deepLink) { _, link in route(link) }\n",
    "        .onChange(of: deepLink) { _, link in route(link) }\n        .onReceive(NotificationCenter.default.publisher(for: PageMeter.openTab)) { selectedTab = $0.object as? Int ?? 3 }\n"))
change("AlerteTCL/Views/AboutView.swift", (
    "        .clipped()\n    }\n\n    private var answer",
    "        .clipped()\n        .onReceive(NotificationCenter.default.publisher(for: PageMeter.openQuestion)) { _ in\n"
    "            guard About.shared.questions(phone: .iphone).prefix(2).contains(question) else { return }\n"
    "            withAnimation(.snappy(duration: 0.35)) { isOpen.toggle() }\n        }\n    }\n\n    private var answer"))
change("AlerteTCL/Views/AboutOpeningView.swift", ("isPlaying: isVisible)", "isPlaying: isVisible && !PageMeter.isTramStill)"))
# « -tram avant » : la vidéo ouverte par l'interface elle-même, comme avant l'essai ; et le temps que prend chaque morceau
change("AlerteTCL/Views/Components/FilmView.swift", (
    "    func play() {\n        guard opening == nil, let movie else { return }\n",
    "    func play() {\n        if PageMeter.isOldFilm { return playAtOnce() }\n        guard opening == nil, let movie else { return }\n        asked = CACurrentMediaTime()\n"
), (
    "                _ = Self.keepsMusic\n",
    "                let begun = CACurrentMediaTime()\n                _ = Self.keepsMusic\n                let quiet = CACurrentMediaTime()\n"
), (
    "                return video\n            }.value\n",
    "                PageMeter.film(\"a cote de l'interface, son puis video\", quiet - begun, CACurrentMediaTime() - quiet)\n                return video\n            }.value\n"
), (
    "    private func play(_ video: AVAsset) {\n        let player = AVPlayer(playerItem: AVPlayerItem(asset: video))\n",
    """    private var asked = 0.0

    private func playAtOnce() {
        guard screen.player == nil, let movie else { return }
        let begun = CACurrentMediaTime()
        asked = begun
        _ = Self.keepsMusic
        let quiet = CACurrentMediaTime()
        let player = AVPlayer(url: movie)
        let made = CACurrentMediaTime()
        run(player)
        PageMeter.film("sur l'interface, son puis lecteur puis depart", quiet - begun, made - quiet, CACurrentMediaTime() - made)
    }

    private func play(_ video: AVAsset) {
        let begun = CACurrentMediaTime()
        let player = AVPlayer(playerItem: AVPlayerItem(asset: video))
        let made = CACurrentMediaTime()
        run(player)
        PageMeter.film("sur l'interface, lecteur puis depart", made - begun, CACurrentMediaTime() - made)
    }

    private func run(_ player: AVPlayer) {
"""
), (
    "                if isReady { self?.onShown?() }\n",
    "                if isReady { self?.onShown?(); PageMeter.film(\"a l'ecran apres\", CACurrentMediaTime() - (self?.asked ?? 0)) }\n"
), (
    "        still.image = UIImage(named: \"Films/\\(film.key)\")\n",
    "        let begun = CACurrentMediaTime()\n        still.image = UIImage(named: \"Films/\\(film.key)\")\n        PageMeter.film(\"image fixe\", CACurrentMediaTime() - begun)\n"
))
PY
grep -c PageMeter AlerteTCL/AlerteTCLApp.swift AlerteTCL/Views/ContentView.swift AlerteTCL/Views/AboutView.swift AlerteTCL/Views/AboutOpeningView.swift AlerteTCL/Views/Components/FilmView.swift
