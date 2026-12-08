import SwiftUI
import Shared

/// Envuelve el núcleo compartido: cada acción sube `version` y las pantallas se recalculan.
@MainActor
final class AppModel: ObservableObject {
    let core: Shared.BrivelApp
    @Published var version = 0
    @Published var message: String?
    @Published var strengthDate: String?  // sesión de fuerza abierta, a pantalla completa

    init() {
        core = Shared.BrivelApp(store: DefaultsStore(), secrets: KeychainStore(),
                                   today: { BrivelAppKt.systemToday() }, httpEngine: nil)
        // La hora local de una actividad importada o grabada: el desfase del iPhone en ese momento
        core.utcOffsetSeconds = { epoch in
            KotlinInt(int: Int32(TimeZone.current.secondsFromGMT(for: Date(timeIntervalSince1970: TimeInterval(epoch.int64Value)))))
        }
    }

    func refresh() {
        version += 1
        Reminders.reschedule(core)  // el texto de cada aviso depende del plan: se rehace tras cada cambio
    }

    /// Ejecuta una acción del núcleo y enseña el error si lo hay.
    func run(_ success: String? = nil, _ block: () throws -> Void) {
        do {
            try block()
            if let success { message = success }
            syncSoon()
        } catch {
            message = error.localizedDescription
        }
        refresh()
    }

    func runAsync(_ success: String? = nil, _ block: @escaping () async throws -> Void) {
        // Al salir de la app, iOS corta enseguida la red (NSURLError -1005): así deja terminar lo que ya está en marcha
        var background = UIBackgroundTaskIdentifier.invalid
        func endBackground() {
            guard background != .invalid else { return }
            UIApplication.shared.endBackgroundTask(background)
            background = .invalid
        }
        background = UIApplication.shared.beginBackgroundTask(expirationHandler: endBackground)
        Task {
            defer { endBackground() }
            do {
                try await block()
                if let success { message = success }
                syncSoon()
            } catch {
                message = readable(error)
            }
            refresh()
        }
    }

    /// El error para enseñarlo; los de red llegan de Ktor como un volcado de NSError.
    private func readable(_ error: Error) -> String {
        let text = error.localizedDescription
        return text.contains("NSURLErrorDomain") ? "Se ha cortado la conexión: inténtalo de nuevo" : text
    }

    private var pending: Task<Void, Never>?

    /// Con la sincronización activada, sube los cambios poco después (varios seguidos, de una vez). Sin red, calla.
    func syncSoon() {
        Task { try? await core.retireFromWatch() }  // sin red, se reintenta en el próximo cambio o al abrir
        guard core.syncCode != nil else { return }
        pending?.cancel()
        pending = Task {
            try? await Task.sleep(nanoseconds: 1_500_000_000)
            if Task.isCancelled { return }
            do {
                if let conflict = try await core.syncDevices() { message = conflict }
            } catch {
                // Solo lo que responde el servidor (copia borrada, otra versión); sin conexión se sube más tarde
                if (error as NSError).userInfo["KotlinException"] is SyncException { message = error.localizedDescription }
            }
            refresh()
        }
    }

    /// Datos frescos sin pulsar nada: intervals.icu, Apple Salud y Garmin si están conectados, y después lo que cambiaron
    /// los otros dispositivos (también sube lo recién llegado). Sin red, la copia guardada.
    func refreshAll() async {
        if core.linkedAthlete != nil { try? await core.sync() }
        if core.data.health != nil { try? await HealthKitReader.shared.sync(core) }
        try? await core.retireFromWatch()
        do { _ = try await core.pullGarmin() } catch {
            // Solo lo que responde el relevo (desconectado desde Garmin Connect); sin conexión, en la próxima vez
            if (error as NSError).userInfo["KotlinException"] is GarminException { message = error.localizedDescription }
        }
        if let conflict = try? await core.syncDevices() { message = conflict }
        refresh()
    }

    func syncNow() {
        pending?.cancel()
        Task {
            do {
                message = try await core.syncDevices() ?? "Sincronizado"
            } catch {
                message = readable(error)
            }
            refresh()
        }
    }
}

@main
struct BrivelMain: App {
    @StateObject private var model = AppModel()

    init() { registerFonts() }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .tint(Palette.ok)
                .font(.ui(17))
                .foregroundStyle(Palette.text)
        }
    }
}

struct RootView: View {
    @EnvironmentObject var model: AppModel
    // Lo abierto vuelve si iOS cierra la app en segundo plano (UX-R10i-006), como `rememberSaveable` en Android. Los
    // argumentos de las capturas del CI (`-tab N`, `-page week`, `-settings YES`, `-strength auto`) mandan: ver `onAppear`
    @SceneStorage("tab") private var tab = UserDefaults.standard.integer(forKey: "tab")
    @SceneStorage("settings") private var settings = UserDefaults.standard.bool(forKey: "settings")  // la rueda del Perfil abre Ajustes
    @SceneStorage("today") private var detail: String?  // la sesión de Hoy abierta con «Detalles ›»
    @SceneStorage("train") private var trainPage: String?  // la parte de Entrenar, Progreso o Perfil abierta en su pantalla
    @SceneStorage("progress") private var progressPage: String?
    @SceneStorage("profile") private var profilePage: String?
    @SceneStorage("strength") private var strength: String?  // la sesión de fuerza abierta
    @SceneStorage("goal") private var changingGoal = false  // «Cambiar objetivo» abierto (R3c P1)
    @State private var launched = false  // `onAppear` vuelve a llegar al cerrar la fuerza: restaurar, solo al abrir
    @Environment(\.scenePhase) private var phase

    /// Vuelve a la raíz de una pestaña: tocarla cuando ya está elegida (UX-R10i-014), como en las apps del sistema.
    private func toRoot(_ t: Int) {
        switch t {
        case 0: detail = nil
        case 2: trainPage = nil
        case 3: progressPage = nil
        case 4: profilePage = nil; settings = false
        default: break
        }
    }

    var body: some View {
        let _ = model.version
        Group {
            if model.core.needsOnboarding {
                OnboardingView().readableWidth()
            } else if changingGoal {
                // «Cambiar objetivo», «Quiero un plan de Brivel» y «Elegir objetivo»: la pregunta encima, sin borrar el
                // objetivo hasta guardar otro; «Atrás» lo deja como estaba (R3c P1, como `changingGoal` en MainActivity.kt)
                OnboardingView(leave: { changingGoal = false }).readableWidth()
            } else {
                // El `set` llega también al tocar la pestaña ya elegida: así se sabe que se ha vuelto a tocar
                TabView(selection: Binding(get: { tab }, set: { if $0 == tab { toRoot($0) }; tab = $0 })) {
                    TodayView(openGoal: { changingGoal = true }, openTrain: { tab = 2 }, detail: $detail).readableWidth()
                        .tabItem { Label { Text("Hoy") } icon: { Image("tab_today").renderingMode(.template) } }.tag(0)
                    CalendarTabView().readableWidth()
                        .tabItem { Label { Text("Calendario") } icon: { Image("tab_calendar").renderingMode(.template) } }.tag(1)
                    TrainView(page: $trainPage).readableWidth()
                        .tabItem { Label { Text("Entrenar") } icon: { Image("sport_strength").renderingMode(.template) } }.tag(2)
                    // «Ir a Ajustes» desde Tu semana u otra parte de Perfil abría esa parte: primero, su raíz (UX-R10i-019)
                    ProgressTabView(openProfile: { tab = 4; profilePage = nil; settings = true }, page: $progressPage).readableWidth()
                        .tabItem { Label { Text("Progreso") } icon: { Image("tab_progress").renderingMode(.template) } }.tag(3)
                    ProfileView(settings: $settings, openGoal: { changingGoal = true }, screen: $profilePage).readableWidth()
                        .tabItem { Label { Text("Perfil") } icon: { Image("tab_profile").renderingMode(.template) } }.tag(4)
                }
            }
        }
        .background(Palette.bg.ignoresSafeArea())
        // Al abrir, al volver a la app y al deslizar hacia abajo en cualquier pantalla
        .task { await model.refreshAll() }
        .onChange(of: phase) { _, now in if now == .active { Task { await model.refreshAll() } } }
        .refreshable { await model.refreshAll() }
        .fullScreenCover(isPresented: Binding(get: { model.strengthDate != nil }, set: { if !$0 { model.strengthDate = nil } })) {
            if let date = model.strengthDate {
                StrengthSessionView(date: date) { model.run { model.core.closeStrength() }; model.strengthDate = nil }.readableWidth().environmentObject(model)
            }
        }
        .onAppear {
            guard !launched else { return }
            launched = true
            let launch = UserDefaults.standard  // los argumentos de lanzamiento llegan aquí; la app nunca guarda estas claves
            if ["tab", "strength", "step"].contains(where: { launch.object(forKey: $0) != nil }) {
                // Capturas del CI: cada lanzamiento enseña lo que piden sus argumentos, no lo que iOS haya restaurado
                let page = launch.string(forKey: "page")
                tab = launch.integer(forKey: "tab")
                settings = launch.bool(forKey: "settings")
                detail = nil
                trainPage = page
                progressPage = page
                profilePage = page
                strength = nil
                changingGoal = false
            } else if let strength {
                model.strengthDate = strength  // con una fecha sin sesión, StrengthSessionView se cierra sola
            }
            // `-strength auto` al lanzar: la última sesión de fuerza de esta semana abierta, para las capturas del CI
            if launch.string(forKey: "strength") == "auto" {
                model.strengthDate = model.core.lastStrengthDate()
            }
        }
        .onChange(of: model.strengthDate) { _, date in strength = date }
        .alert(model.message ?? "", isPresented: Binding(get: { model.message != nil }, set: { if !$0 { model.message = nil } })) {
            Button("Vale", role: .cancel) {}
        }
    }
}
