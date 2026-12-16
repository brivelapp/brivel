import ActivityKit
import AppIntents

// Lo que comparten la app y la extensión de la Actividad en vivo del descanso (UX T8.1, R4 P-04 A). La extensión no enlaza
// el núcleo: solo pinta lo que la app le manda y, al pulsar un botón, el intent se ejecuta en el proceso de la app
// (LiveActivityIntent), que llama al núcleo (adjustRest, skipRest) por el puente de abajo.

struct RestAttributes: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        var start: Date  // cuándo empezó el descanso (el principio del intervalo de la cuenta atrás)
        var end: Date  // cuándo acaba, del núcleo (restEnd): +15 s lo mueve
        var next: String  // «A por la siguiente serie.», del núcleo (restNextText)
        var done: String  // «Descanso terminado», del núcleo (REST_DONE)
    }

    var date: String  // la sesión a la que pertenece el descanso
}

/// Lo que la app instala al arrancar (BrivelMain.init). Sin app delante no hace nada: el núcleo es de la app.
enum RestBridge {
    @MainActor static var adjust: ((Int) -> Void)?
    @MainActor static var skip: (() -> Void)?
}

struct AddRestIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Sumar 15 segundos al descanso"

    func perform() async throws -> some IntentResult {
        await MainActor.run { RestBridge.adjust?(15) }
        return .result()
    }
}

struct SkipRestIntent: LiveActivityIntent {
    static let title: LocalizedStringResource = "Saltar el descanso"

    func perform() async throws -> some IntentResult {
        await MainActor.run { RestBridge.skip?() }
        return .result()
    }
}
