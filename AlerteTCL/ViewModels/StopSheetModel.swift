import Foundation
import Shared

/// La fiche d'un arrêt ouverte à l'écran : demande les passages de chaque quai et la fiche horaire de chaque sens, rapporte les réponses à
/// `StopSheetAnswers` (module partagé) et publie ce qu'il faut en montrer.
@MainActor
final class StopSheetModel: ObservableObject {
    @Published private(set) var sheet: Shared.StopSheet
    private let stop: MergedStop
    private let stopIds: [KotlinInt]
    private let answers: StopSheetAnswers
    /// Les réponses arrivent souvent au même instant : la fiche se redessine une fois pour toutes.
    private let redraw = Throttle(interval: .milliseconds(200))

    init(stop: MergedStop) {
        self.stop = stop
        let dessertes = stop.stops.map { (KotlinInt(value: $0.id), $0.desserte) }
        stopIds = dessertes.map { $0.0 }
        answers = StopSheetAnswers(stopName: stop.nom, dessertes: Dictionary(dessertes) { first, _ in first })
        sheet = answers.sheet()
    }

    /// De nouvelles positions : seules celles des lignes de l'arrêt passent au module partagé.
    func vehiclesMoved(_ vehicles: [Vehicle]) {
        let lines = Set(stop.allLines)
        answers.vehiclesMoved(vehicles: vehicles.filter { lines.contains($0.lineName) }.map(\.shared))
        show()
    }

    /// Chaque quai s'affiche dès qu'il répond : l'attente perçue est celle du plus rapide, pas du plus lent. Le bout de chaque ligne donne
    /// aussi les sens où rien n'est annoncé ; il est gardé d'une fois sur l'autre : le redemander ne coûte rien, et il revient avec le réseau.
    func refresh() async {
        answers.startRefresh()
        await withTaskGroup(of: Void.self) { group in
            group.addTask { @MainActor [self] in
                answers.terminiAnswered(received: (try? await LineTermini.shared.all()) ?? [:])
                show()
            }
            for quay in stopIds.map(\.int32Value) {
                group.addTask { @MainActor [self] in
                    let received = try? await TransitStopService.companion.shared.fetchPassagesForStop(stopId: quay)
                    answers.quayAnswered(stopId: quay, received: received)
                    show()
                }
            }
        }
    }

    func retry() async {
        answers.retry()
        show()
        await refresh()
    }

    private func show() {
        redraw { [weak self] in
            guard let self else { return }
            readTimetables()
            sheet = answers.sheet()
        }
    }

    private func readTimetables() {
        for group in answers.timetablesToAsk() {
            Task {
                do {
                    let timetable = try await TimetableService.companion.shared.findForStop(
                        line: group.line, direction: group.directionCode, destination: group.terminus, stopIds: stopIds, stopName: stop.nom
                    )
                    answers.timetableAnswered(key: group.key, timetable: timetable)
                } catch {
                    answers.timetableFailed(key: group.key)
                }
                show()
            }
        }
    }
}
