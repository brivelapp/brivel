import ActivityKit
import Foundation
import Shared

/// La Actividad en vivo del descanso (UX T8.1): la app la pone, la mueve y la quita según lo que dice el núcleo
/// (`rest(date:)`); la cuenta atrás la pinta el sistema (extensión RestWidget). Sin cuenta atrás propia.
enum RestLive {
    /// La sesión de la actividad en marcha, si la hay.
    static var date: String? { Activity<RestAttributes>.activities.first?.attributes.date }

    /// El descanso en marcha de la primera de `dates` que lo tenga; lo pone en la actividad y devuelve cuándo acaba.
    /// Sin ninguno en marcha, quita la actividad.
    @discardableResult
    static func sync(core: Shared.BrivelApp, dates: [String]) -> RestState? {
        let now = Date().timeIntervalSince1970
        guard let (date, rest) = dates.lazy.compactMap({ d in core.rest(date: d).map { (d, $0) } })
            .first(where: { Double($0.1.endsAt) / 1000 > now }) else {
            for a in Activity<RestAttributes>.activities { Task { await a.end(nil, dismissalPolicy: .immediate) } }
            return nil
        }
        let end = Date(timeIntervalSince1970: Double(rest.endsAt) / 1000)
        let state = RestAttributes.ContentState(
            start: end.addingTimeInterval(-Double(rest.seconds)), end: end,
            next: RestKt.restNextText(exercise: nil, set: 0), done: RestKt.REST_DONE)
        let content = ActivityContent(state: state, staleDate: end)
        if let a = Activity<RestAttributes>.activities.first(where: { $0.attributes.date == date }) {
            Task { await a.update(content) }
        } else if ActivityAuthorizationInfo().areActivitiesEnabled {
            for a in Activity<RestAttributes>.activities { Task { await a.end(nil, dismissalPolicy: .immediate) } }
            _ = try? Activity.request(attributes: RestAttributes(date: date), content: content)
        }
        return rest
    }
}
