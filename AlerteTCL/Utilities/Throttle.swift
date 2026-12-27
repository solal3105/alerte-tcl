import Foundation

/// Fait un travail tout de suite, puis, tant qu'on le redemande, une fois par `interval` au plus : une rafale de demandes n'en fait que deux.
@MainActor
final class Throttle {
    private let interval: Duration
    private var isResting = false
    private var awaited: (@MainActor () -> Void)?

    init(interval: Duration) {
        self.interval = interval
    }

    func callAsFunction(_ work: @escaping @MainActor () -> Void) {
        guard !isResting else {
            awaited = work
            return
        }
        isResting = true
        work()
        Task {
            try? await Task.sleep(for: interval)
            isResting = false
            guard let next = awaited else { return }
            awaited = nil
            self(next)
        }
    }
}
