import SwiftUI
import Accessibility  // AccessibilityNotification (iOS 17)
import UIKit
import UserNotifications
import Shared

/// Envuelve el núcleo compartido: cada acción sube `version` y las pantallas se recalculan.
@MainActor
final class AppModel: ObservableObject {
    let core: Shared.BrivelApp
    @Published var version = 0
    @Published var notice: Notice?  // lo que se dice tras una acción: el aviso común (Notice.swift)
    @Published var strengthDate: String?  // sesión de fuerza abierta, a pantalla completa
    // Lo que mide la barra de acción de la fuerza: el aviso se pone por encima y nunca la tapa (decisión 1, §1.2)
    @Published var bottomBar: CGFloat = 0
    // Un destino como dirección de la web («/progreso/carga»): el de un widget de Hoy o el de «¿Tienes reloj?». RootView lo
    // abre en su pestaña (R3a P2 y P7)
    @Published var opening: String?

    init() {
        core = Shared.BrivelApp(store: DefaultsStore(), secrets: KeychainStore(),
                                   today: { BrivelAppKt.systemToday() }, httpEngine: nil)
        core.connectEmpty = TextsKt.CONNECT_EMPTY_IOS  // lo que esa plataforma puede conectar (R8 §P8)
        // La hora local de una actividad importada o grabada: el desfase del iPhone en ese momento
        core.utcOffsetSeconds = { epoch in
            KotlinInt(int: Int32(TimeZone.current.secondsFromGMT(for: Date(timeIntervalSince1970: TimeInterval(epoch.int64Value)))))
        }
        WatchPairing.shared.start()
        // Con un descanso en marcha (la app se cerró desde Recientes), la sesión abierta desde el primer pintado (R4 P-05,
        // crítica de R10i: decidirlo en onAppear la enseñaba un instante cerrada)
        if let rest = core.rest(date: BrivelAppKt.systemToday().description), Double(rest.endsAt) / 1000 > Date().timeIntervalSince1970 {
            strengthDate = rest.date
        }
        RestOpener.shared.open = { [weak self] date in self?.strengthDate = date }  // tocar «Descanso terminado» abre la sesión
    }

    func open(_ target: String) { opening = target }

    /// Pone la Actividad en vivo del descanso al día con el núcleo (UX T8.1). Con la app fuera de pantalla (los botones de
    /// la actividad la ejecutan ahí) también rehace el aviso de fin: +15 s lo mueve y «Saltar» lo quita.
    func syncRestLive() {
        let rest = RestLive.sync(core: core, dates: [strengthDate, RestLive.date, BrivelAppKt.systemToday().description].compactMap { $0 })
        guard UIApplication.shared.applicationState != .active else { return }
        if let rest {
            RestAlert.schedule(at: Date(timeIntervalSince1970: Double(rest.endsAt) / 1000), date: rest.date, exercise: nil, set: 0)
        } else {
            RestAlert.cancel()
        }
    }

    /// Los botones de la Actividad en vivo llaman al mismo sitio que los de la sesión (RestBridge, RestShared.swift).
    func installRestBridge() {
        RestBridge.adjust = { [weak self] s in
            guard let self else { return }
            run { core.adjustRest(seconds: Int32(s)) }
        }
        RestBridge.skip = { [weak self] in
            guard let self else { return }
            run { core.skipRest() }
        }
    }

    /// Lo dice VoiceOver sin aviso a la vista: recuentos y textos que ya se ven en la pantalla (UX T4).
    func announce(_ text: String) { AccessibilityNotification.Announcement(text).post() }

    func refresh() {
        version += 1
        syncRestLive()
        Reminders.reschedule(core)  // el texto de cada aviso depende del plan: se rehace tras cada cambio
    }

    /// Enseña el aviso en lugar del que hubiera, y VoiceOver lo lee: el texto y después la acción (WCAG 4.1.3). Con
    /// prioridad alta, que el foco pase al control siguiente no lo corta.
    func show(_ text: String, undo: Bool = false, action: (title: String, run: () -> Void)? = nil) {
        notice = Notice(text: text, undo: undo, action: action)
        var spoken = AttributedString(undo ? "\(text). Deshacer" : action.map { "\(text). \($0.title)" } ?? text)
        spoken.accessibilitySpeechAnnouncementPriority = .high
        AccessibilityNotification.Announcement(spoken).post()
    }

    /// Adónde vuelve el foco de VoiceOver tras «Deshacer»: el mismo sitio que tras la acción (R4 P-08).
    private var refocus: (() -> Void)?

    /// Antes de cada acción del usuario: lo que se podía deshacer era de la anterior y su «Deshacer» ya no vale.
    private func begin() {
        core.forgetUndo()
        refocus = nil
        if notice?.undo == true { notice = nil }
    }

    /// Ejecuta una acción del núcleo y la dice en el aviso, o su error. Si el núcleo la puede deshacer, el aviso es el suyo
    /// y lleva «Deshacer» (UX T2, como `run` en App.tsx); si no, `success`. `focus` lleva el foco de VoiceOver al control
    /// siguiente cuando el pulsado desaparece («La he hecho», «Quitar de Hoy»), y otra vez tras «Deshacer». Devuelve si salió
    /// bien: con un error, la pantalla se queda donde estaba («Revisa el peso…» no pasa a la serie siguiente).
    @discardableResult
    func run(_ success: String? = nil, focus: (() -> Void)? = nil, _ block: () throws -> Void) -> Bool {
        begin()
        defer { refresh() }
        do {
            try block()
            if let text = core.undoText { show(text, undo: true); refocus = focus } else if let success { show(success) }
            if let focus { DispatchQueue.main.asyncAfter(deadline: .now() + 0.1, execute: focus) }  // tras pintar: puede ser nuevo
            syncSoon()
            return true
        } catch {
            show(readable(error))
            return false
        }
    }

    /// «Deshacer» del aviso. No pasa por `begin`: `forgetUndo` borraría lo que va a deshacer.
    func undo() {
        do {
            show(try core.undo())
            if let refocus { DispatchQueue.main.asyncAfter(deadline: .now() + 0.1, execute: refocus) }
            syncSoon()
        } catch {
            show(readable(error))
        }
        refocus = nil
        refresh()
    }

    /// Las acciones asíncronas no se deshacen: su aviso nunca lleva «Deshacer».
    func runAsync(_ success: String? = nil, _ block: @escaping () async throws -> Void) {
        begin()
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
                if let success { show(success) }
                syncSoon()
            } catch {
                showSyncError(error)
            }
            refresh()
        }
    }

    /// El error para enseñarlo; los de red llegan de Ktor como un volcado de NSError. Los de la sincronización ya vienen en
    /// llano del núcleo (SyncErrors.kt): se pintan tal cual.
    private func readable(_ error: Error) -> String {
        if let kotlin = (error as NSError).userInfo["KotlinException"] as? KotlinThrowable {
            return ErrorTextsKt.userMessage(e: kotlin, action: nil)  // el texto en llano es del núcleo (ErrorTexts.kt)
        }
        let text = error.localizedDescription
        return text.contains("NSURLErrorDomain") ? ErrorTextsKt.NETWORK_TEXT : text
    }

    /// Un fallo al sincronizar. Si el dispositivo ya no está unido (401), el aviso lleva «Unirlo» y abre la vista de unirse.
    func showSyncError(_ error: Error) {
        let kotlin = (error as NSError).userInfo["KotlinException"] as? KotlinThrowable
        if SyncErrorsKt.isSyncUnlinked(e: kotlin) {
            show(readable(error), action: (SyncErrorsKt.SYNC_REJOIN_ACTION, { [weak self] in self?.open("/perfil/ajustes/sync") }))
        } else {
            show(readable(error))
        }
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
                if let conflict = try await core.syncDevices() { show(conflict) }
            } catch {
                // Solo lo que responde el servidor (copia borrada, otra versión); sin conexión se sube más tarde
                if (error as NSError).userInfo["KotlinException"] is SyncException { showSyncError(error) }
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
            if (error as NSError).userInfo["KotlinException"] is GarminException { show(readable(error)) }
        }
        if let conflict = try? await core.syncDevices() { show(conflict) }
        refresh()
    }

    func syncNow() {
        pending?.cancel()
        Task {
            do {
                show(try await core.syncDevices() ?? "Sincronizado")
            } catch {
                showSyncError(error)
            }
            refresh()
        }
    }
}

@main
struct BrivelMain: App {
    @StateObject private var model: AppModel

    init() {
        registerFonts()
        // Ya aquí y no al pintar: los botones de la Actividad en vivo pueden arrancar la app sin ventana
        let model = AppModel()
        model.installRestBridge()
        _model = StateObject(wrappedValue: model)
        // Antes de acabar de arrancar, como pide Apple: si se abre tocando «Descanso terminado», no se pierde
        UNUserNotificationCenter.current().delegate = RestOpener.shared
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .tint(Palette.ok)
                .font(.ui(.headline))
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
    @SceneStorage("today") private var detail: String?  // la sesión de Hoy abierta con «Detalles»
    @SceneStorage("train") private var trainPage: String?  // la parte de Entrenar, Progreso o Perfil abierta en su pantalla
    @SceneStorage("progress") private var progressPage: String?
    @SceneStorage("profile") private var profilePage: String?
    @SceneStorage("strength") private var strength: String?  // la sesión de fuerza abierta
    @SceneStorage("goal") private var changingGoal = false  // «Cambiar objetivo» abierto (R3c P1)
    @SceneStorage("fromToday") private var fromToday = false  // abierto desde un widget de Hoy: «‹ Hoy» vuelve en un paso
    @State private var editToday = false  // «Editar Hoy» abierto; `-edit YES` lo abre para las capturas del CI
    @State private var settingsPage: String?  // Ajustes › Apple Salud o intervals.icu, abierta desde Hoy (R3a P2 y P7)
    @State private var calendarDay: String?  // el día que pide «Esta semana» al Calendario
    @State private var launched = false  // `onAppear` vuelve a llegar al cerrar la fuerza: restaurar, solo al abrir
    @Environment(\.scenePhase) private var phase

    /// Vuelve a la raíz de una pestaña: tocarla cuando ya está elegida (UX-R10i-014), como en las apps del sistema.
    private func toRoot(_ t: Int) {
        switch t {
        case 0: detail = nil
        case 2: trainPage = nil
        case 3: progressPage = nil
        case 4: profilePage = nil; settings = false; settingsPage = nil
        default: break
        }
    }

    /// El destino de un widget o de «¿Tienes reloj?» (una dirección de la web, `WidgetView.target` o `connectRoute`) en su
    /// pestaña y su subpantalla, con la tabla de §2.2 de la especificación de T3 (R3a P2, R4 P-11).
    private func open(_ target: String) {
        let parts = target.split(separator: "/").map(String.init)  // "/progreso/cuerpo/sleep": progreso, cuerpo, sleep
        let page = parts.count > 1 ? parts[1] : nil
        let sub = parts.count > 2 ? parts[2] : nil
        switch parts.first {
        case "calendario":
            calendarDay = page
            tab = 1
        case "progreso":
            switch page {
            case "cuerpo": progressPage = sub.map { "body/\($0)" }  // el pliegue «Tu cuerpo» con esa métrica abierta
            case "carga": progressPage = "load"
            case "medidas": progressPage = "measures"
            case "medallas": progressPage = "medals"
            default: progressPage = nil
            }
            tab = 3
        case "perfil":
            profilePage = page == "objetivo" ? "goal" : nil
            settings = page == "ajustes"
            settingsPage = sub == "salud" ? "health" : sub
            tab = 4
        default:
            return
        }
        fromToday = true
    }

    /// «‹ Hoy»: deja el destino en su raíz y vuelve a Hoy en un paso (regla K9 de R2).
    private func backToToday() {
        fromToday = false
        toRoot(tab)
        tab = 0
    }

    /// La subpantalla de una pestaña: abierta desde Hoy, su «‹» vuelve a Hoy en un paso; cualquier otro cambio la deja en
    /// su pestaña, como siempre.
    private func subpage(_ value: Binding<String?>) -> Binding<String?> {
        Binding(get: { value.wrappedValue }, set: { new in
            if new == nil && fromToday { backToToday() } else { fromToday = false; value.wrappedValue = new }
        })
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
                // Cambiar de pestaña a mano deja lo abierto desde Hoy: su «‹ Hoy» ya no vuelve en un paso
                let back: (() -> Void)? = fromToday ? backToToday : nil
                TabView(selection: Binding(get: { tab }, set: { if $0 == tab { toRoot($0) }; fromToday = false; tab = $0 })) {
                    TodayView(openGoal: { changingGoal = true }, detail: $detail, editing: $editToday).readableWidth()
                        .tabItem { Label { Text("Hoy") } icon: { Image("tab_today").renderingMode(.template) } }.tag(0)
                    CalendarTabView(request: $calendarDay, back: back).readableWidth()
                        .tabItem { Label { Text("Calendario") } icon: { Image("tab_calendar").renderingMode(.template) } }.tag(1)
                    TrainView(page: $trainPage).readableWidth()
                        .tabItem { Label { Text("Entrenar") } icon: { Image("sport_strength").renderingMode(.template) } }.tag(2)
                    // «Ir a Ajustes» desde Tu semana u otra parte de Perfil abría esa parte: primero, su raíz (UX-R10i-019)
                    ProgressTabView(openProfile: { fromToday = false; tab = 4; profilePage = nil; settings = true },
                                    page: subpage($progressPage), back: back).readableWidth()
                        .tabItem { Label { Text("Progreso") } icon: { Image("tab_progress").renderingMode(.template) } }.tag(3)
                    ProfileView(settings: $settings, openGoal: { changingGoal = true }, screen: subpage($profilePage),
                                settingsPage: $settingsPage, back: back).readableWidth()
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
            NoticeWindow.install(model)
            let launch = UserDefaults.standard  // los argumentos de lanzamiento llegan aquí; la app nunca guarda estas claves
            if ["tab", "strength", "step"].contains(where: { launch.object(forKey: $0) != nil }) {
                // Capturas del CI: cada lanzamiento enseña lo que piden sus argumentos, no lo que iOS haya restaurado
                let page = launch.string(forKey: "page")
                tab = launch.integer(forKey: "tab")
                settings = launch.bool(forKey: "settings")
                editToday = launch.bool(forKey: "edit")
                settingsPage = launch.string(forKey: "settingsPage")  // `-settingsPage sync`: la vista de unirse con el código
                detail = nil
                trainPage = page
                progressPage = page
                profilePage = page
                strength = nil
                model.strengthDate = nil  // ni la sesión que abre un descanso en marcha (AppModel.init)
                changingGoal = false
                fromToday = false
            } else if let strength {
                model.strengthDate = strength  // con una fecha sin sesión, StrengthSessionView se cierra sola
            }
            // `-strength auto` al lanzar: la última sesión de fuerza de esta semana abierta, para las capturas del CI
            if launch.string(forKey: "strength") == "auto" {
                model.strengthDate = model.core.lastStrengthDate()
            }
            // `-rest YES` al lanzar: «Serie hecha» en la serie que toca de esa sesión, con su descanso y su aviso, para las
            // capturas del CI (UX T4); `-rest set`, lo mismo pero en la vista «Serie», con la barra del descanso dentro de la
            // barra de acción (decisión 1 §1.2). Apunta la serie de verdad: el CI vuelve a escribir los datos después
            if launch.string(forKey: "rest") != nil, let date = model.strengthDate, let next = model.core.resumeSet(date: date),
               let e = model.core.strengthScreen(date: date)?.exercises[Int(next.exercise)] {
                model.run { try model.core.setDone(date: date, exercise: e.name, set: next.set, weightKg: e.weightKg, reps: e.repsLow, kind: nil) }
            }
            // `-record paused` al lanzar: una grabación en pausa, con «Seguir» y «Terminar y guardar» (decisión 5), para el CI
            if launch.string(forKey: "record") == "paused" {
                let now = Int64(Date().timeIntervalSince1970)
                if model.core.recordingView(time: now) == nil { try? model.core.startRecording(sport: "running", time: now) }
                model.core.pauseRecording(time: now)
            }
            // `-notice "Fuerza: hecha"` al lanzar: el aviso con «Deshacer», para ver en las capturas del CI que queda encima
            if let text = launch.string(forKey: "notice") { model.show(text, undo: true) }
            // `-noticeAction YES`: el aviso del 401 al sincronizar, con «Unirlo» (UX T6, P8)
            if launch.bool(forKey: "noticeAction") {
                model.show(SyncErrorsKt.SYNC_UNLINKED, action: (SyncErrorsKt.SYNC_REJOIN_ACTION, { model.open("/perfil/ajustes/sync") }))
            }
            // `-move auto` al lanzar: el Calendario en el próximo día con sesión, con su hoja «Mover» abierta (SessionItem),
            // para las capturas del CI (R3a P4)
            if launch.string(forKey: "move") == "auto" {
                let f = DateFormatter()
                f.calendar = Calendar(identifier: .gregorian)
                f.locale = Locale(identifier: "en_US_POSIX")
                f.dateFormat = "yyyy-MM-dd"
                let week = (0..<7).compactMap { Calendar.current.date(byAdding: .day, value: $0, to: Date()) }.map { f.string(from: $0) }
                if let next = week.first(where: { (try? model.core.day(date: $0))?.items.isEmpty == false }) {
                    calendarDay = next
                    tab = 1
                }
            }
        }
        .onChange(of: model.strengthDate) { _, date in strength = date }
        .onChange(of: model.opening) { _, target in
            guard let target else { return }
            model.opening = nil
            open(target)
        }
    }
}
