import SwiftUI
import Shared

private let goals: [(GoalKind, String, String)] = [
    (.race, "Preparar una carrera", "Con fecha: carrera, bici, natación, triatlón…"),
    (.fitness, "Cardio y salud", "Sobre todo cardio (unas 5 h a la semana) y 2 o 3 días de fuerza."),
    (.strength, "Fuerza y músculo", "Sobre todo pesas (3 o 4 días) y el cardio mínimo para la salud."),
]
private let ownGoal: (GoalKind, String, String) = (.own, "Ya tengo mi rutina", "Apuntas tus rutinas y tus series; Brivel guarda tu progreso.")
private let raceSports = [("running", "Carrera a pie"), ("cycling", "Bici"), ("swimming_pool", "Natación"),
                          ("triathlon", "Triatlón"), ("duathlon", "Duatlón")]

private let questions = 7  // objetivo, deportes, semana, fuerza, nivel, año y aviso de salud; sin plan, solo 3

/// Una pregunta por pantalla (lienzo de Pulso, 2026-11-03): atrás, progreso, la pregunta y «Siguiente» abajo. Sin atajos.
private struct Question<Content: View>: View {
    let number: Int
    let title: String
    var subtitle: String?
    let back: (() -> Void)?
    var next = "Siguiente"
    var nextEnabled = true
    var total = questions
    let onNext: () -> Void
    @ViewBuilder var content: Content

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.cards) {
                Text(title).font(.ui(.question, .heavy, relativeTo: .largeTitle))
                if let subtitle { Secondary(subtitle) }
                content
            }
            .frame(maxWidth: .infinity, alignment: .leading).padding(Space.screenX)
        }
        .keyboardDone()
        // «Atrás», los pasos y «Siguiente» flotan: el contenido pasa por detrás en vez de cortarse (Gabriel, 2026-12-30)
        .safeAreaInset(edge: .top, spacing: 0) {
            HStack(spacing: Space.group) {
                if let back {
                    Button(action: back) {
                        Image(systemName: "chevron.left").font(.ui(.headline, .semibold)).frame(width: 44, height: 44)
                            .glass(Palette.surface, in: Circle())
                    }
                    .buttonStyle(RowStyle())
                    .accessibilityLabel("Atrás")
                }
                if number > 0 {
                    HStack(spacing: Space.tight) {
                        ForEach(0..<total, id: \.self) { i in Capsule().fill(i < number ? Palette.ok : Palette.chip).frame(height: 6) }
                    }
                    .accessibilityElement()
                    .accessibilityLabel("Paso \(number) de \(total)")
                }
            }
            .padding(.horizontal, Space.screenX).padding(.vertical, Space.row)
            .frame(maxWidth: .infinity, alignment: .leading).fadingBar(.top)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            Button(next, action: onNext).buttonStyle(PrimaryStyle(wide: true)).disabled(!nextEnabled)
                .padding(.horizontal, Space.screenX).padding(.vertical, Space.row)
        }
        .background(Palette.bg)
        .accessibilityAction(.escape) { back?() }  // el gesto de escape de VoiceOver, como «Atrás» (UX-R10i-017)
    }
}

/// Primera vez: bienvenida y una pregunta por pantalla hasta el aviso de salud. Con perfil, solo el objetivo. Con `leave`
/// («Cambiar objetivo», que no borra el que hay), sin la portada: «Atrás» en la primera pregunta vuelve sin cambiar nada
/// (R3c P1, como Onboarding.kt), y se llama también al guardar.
struct OnboardingView: View {
    @EnvironmentObject var model: AppModel
    var leave: (() -> Void)? = nil
    @State private var step = UserDefaults.standard.object(forKey: "step") == nil ? -1 : UserDefaults.standard.integer(forKey: "step")  // `-step 6` en el CI
    @State private var goal: GoalKind? = UserDefaults.standard.string(forKey: "goal") == "race" ? .race : nil  // `-goal race` en el CI
    @State private var joining = false  // «Ya uso Brivel en otro dispositivo»
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var raceName = ""
    @State private var raceSport = "running"
    @State private var raceDate = Calendar.current.date(byAdding: .month, value: 3, to: Date()) ?? Date()
    @State private var distance = ""
    @State private var trail = false
    @State private var priority = "A"
    @State private var draft = ProfileDraft(nil)
    @State private var accepted = false

    private var hasProfile: Bool { model.core.hasPlanProfile }  // sin días (venía sin plan): se pregunta todo
    private var own: Bool { goal == .own }  // sin plan: solo el año y el aviso de salud
    private var total: Int { own ? 3 : questions }

    private var race: RaceInfo? {
        guard goal == .race else { return nil }
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        f.locale = Locale(identifier: "en_US_POSIX")
        let km = Double(distance.replacingOccurrences(of: ",", with: "."))
        return RaceInfo(name: raceName.trimmingCharacters(in: .whitespaces), sport: raceSport, date: f.string(from: raceDate),
                        priority: priority, distanceKm: km.map { KotlinDouble(double: $0) }, trail: trail)
    }

    private func save() {
        guard let goal else { return }
        let profile = draft.core
        let race = self.race
        let firstTime = !hasProfile
        let year = draft.birthYear.map { KotlinInt(int: Int32(clamping: $0)) }
        model.run {
            if goal == .own && firstTime {
                try model.core.startWithoutPlan(birthYear: year)
            } else {
                if firstTime { model.core.saveProfile(profile: profile) }
                try model.core.setGoal(kind: goal, race: race)
            }
            leave?()
        }
    }

    /// Primera pantalla (R5 §P4, opción A): la portada de la web en el móvil. Marca, titular, la frase y un Hoy de ejemplo; abajo,
    /// en la zona del pulgar, lo que se guarda y dónde, «Empezar», «Ya uso Brivel en otro dispositivo» y la política
    /// (CUMPLIMIENTO, 1). Con letra de accesibilidad, lo de abajo va tras el contenido, en el mismo desplazamiento.
    @ViewBuilder private var welcome: some View {
        if joining {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.cards) {
                    BackButton(label: "Atrás") { joining = false }
                    SyncSection(allowCreate: false, joinNow: true)
                }.padding(Space.screenX)
            }
            .background(Palette.bg)
            .accessibilityAction(.escape) { joining = false }
        } else {
            let top = VStack(alignment: .leading, spacing: Space.cards) {
                Text("brivel").font(.ui(.title, .heavy, relativeTo: .title3)).foregroundStyle(Palette.ok).accessibilityAddTraits(.isHeader)
                Text("El sistema operativo de tu cuerpo").font(.ui(.display, .heavy, relativeTo: .largeTitle)).fixedSize(horizontal: false, vertical: true)
                Text("Brivel te dice qué entrenar hoy y por qué, con tus datos: tu sueño, tu pulso y el tiempo que tienes de verdad.")
                    .font(.ui(.body)).foregroundStyle(Palette.muted)
                Module {
                    Secondary("Ejemplo")
                    Text("Hoy: rodaje suave, 52 min").font(.ui(.headline, .bold))
                    HStack {
                        Text("Rodaje suave").font(.ui(.body, .bold))
                        Spacer()
                        Text("5:33-6:17 /km").font(.num(.s))
                    }
                    ForEach(Array([("Z1", "Calentamiento · 10 min"), ("Z2", "Principal · 37 min"), ("Z1", "Vuelta a la calma · 5 min")].enumerated()), id: \.offset) { _, z in
                        HStack(spacing: Space.row) { ZoneChip(zone: z.0); Text(z.1).font(.ui(.secondary)) }
                    }
                }.accessibilityElement(children: .combine).accessibilityLabel("Ejemplo de Hoy")
            }
            let bottom = VStack(spacing: Space.row) {
                RescueCard()
                Text("Gratis, sin cuenta y con tus datos en este móvil.").font(.ui(.secondary)).foregroundStyle(Palette.muted).multilineTextAlignment(.center)
                Button("Empezar") { step = 1 }.buttonStyle(PrimaryStyle(wide: true))
                Button("Ya uso Brivel en otro dispositivo") { joining = true }.buttonStyle(TextActionStyle()).frame(minHeight: 44)
                Link("Política de privacidad", destination: URL(string: TextsKt.PRIVACY_URL)!).font(.ui(.secondary)).foregroundStyle(Palette.muted).frame(minHeight: 44)
            }
            if typeSize.isAccessibilitySize {
                ScrollView { VStack(alignment: .leading, spacing: Space.cards) { top; bottom }.padding(Space.screenX) }.background(Palette.bg)
            } else {
                ScrollView { top.padding(Space.screenX) }.background(Palette.bg)
                    .safeAreaInset(edge: .bottom) { bottom.padding(.horizontal, Space.screenX).padding(.top, Space.section).padding(.bottom, Space.row).fadingBar(.bottom) }
            }
        }
    }

    var body: some View {
        switch step == -1 ? (hasProfile || leave != nil ? 1 : 0) : step {
        case 0:
            welcome
        case 1:
            let raceOk = goal != .race || !raceName.trimmingCharacters(in: .whitespaces).isEmpty
            let back: (() -> Void)? = leave ?? (hasProfile ? nil : ({ step = 0 } as () -> Void))
            Question(number: hasProfile ? 0 : 1, title: "¿Cómo quieres usar Brivel?", subtitle: "Podrás cambiarlo cuando quieras.",
                     back: back, next: hasProfile ? "Guardar objetivo" : "Siguiente",
                     nextEnabled: goal != nil && raceOk, total: total, onNext: { if hasProfile { save() } else { step = own ? 6 : 2 } }) {
                // Muestra B (2026-11-18): los objetivos con plan juntos y «sin plan» aparte, para que no parezca otro objetivo
                groupTitle("Con un plan que Brivel ajusta cada día")
                ForEach(goals, id: \.1) { kind, title, text in
                    if kind == .race && goal == .race {
                        // Elegida, la tarjeta se abre y pregunta dentro por la carrera: aparte, tres tarjetas más abajo, no se
                        // entendía de qué era (Gabriel, 2026-12-31)
                        Module(accent: Palette.ok, background: Palette.okSoft) {
                            goalText(title, text).accessibilityElement(children: .combine).accessibilityAddTraits([.isButton, .isSelected])
                            raceFields
                        }
                    } else {
                        Button { goal = kind } label: {
                            Module(accent: goal == kind ? Palette.ok : nil, background: goal == kind ? Palette.okSoft : Palette.surface) { goalText(title, text) }
                        }
                        .buttonStyle(RowStyle())
                        .accessibilityAddTraits(goal == kind ? .isSelected : [])
                    }
                }
                groupTitle("Sin plan")
                Button { goal = ownGoal.0 } label: {
                    Module(accent: own ? Palette.ok : nil, background: own ? Palette.okSoft : Palette.surface) {
                        Text(ownGoal.1).font(.section).foregroundStyle(Palette.text)
                        Secondary(ownGoal.2)
                    }
                }
                .buttonStyle(RowStyle())
                .accessibilityAddTraits(own ? .isSelected : [])
            }
        case 2:
            Question(number: 2, title: "¿Qué deportes haces?", subtitle: "Si no marcas nada, el plan es de caminar.",
                     back: { step = 1 }, onNext: { step = 3 }) {
                SportPicker(cardio: draft.cardio) { draft.cardio = $0 }
            }
        case 3:
            Question(number: 3, title: "¿Cuánto tiempo tienes cada día?", subtitle: "Lo podrás cambiar cuando quieras.",
                     back: { step = 2 }, nextEnabled: draft.days.values.contains { $0 > 0 }, onNext: { step = 4 }) {
                Module { WeekBars(days: draft.days) { draft.days = $0 } }
            }
        case 4:
            Question(number: 4, title: "¿Dónde haces fuerza?", subtitle: "La fuerza ayuda a cualquier deporte y a la salud.",
                     back: { step = 3 }, onNext: { step = 5 }) {
                ChoiceCards(options: strengthChoices, selected: draft.strength) { draft.strength = $0 }
            }
        case 5:
            Question(number: 5, title: "¿Cuánto entrenas ahora?", subtitle: "Para empezar a tu medida.",
                     back: { step = 4 }, onNext: { step = 6 }) {
                ChoiceCards(options: levelChoices, selected: draft.level) { draft.level = $0 }
            }
        case 6:
            Question(number: own ? 2 : 6, title: "¿En qué año naciste?", subtitle: own ? "Hace falta para usar Brivel." : "Para calcular tus zonas de pulso.",
                     back: { step = own ? 1 : 5 }, nextEnabled: ageOk(draft.birthYear), total: total, onNext: { step = 7 }) {
                TextField("1990", text: Binding(get: { draft.birthYear.map(String.init) ?? "" },
                                                set: { draft.birthYear = Int($0.filter(\.isNumber).prefix(4)) }))
                    .keyboardType(.numberPad).fieldBox().font(.mono(.title))
                if (draft.birthYear ?? 0) >= 1000 && !ageOk(draft.birthYear) {
                    Secondary("Hace falta tener al menos \(TextsKt.MIN_AGE) años.", color: Palette.caution)
                }
            }
        default:
            Question(number: own ? 3 : 7, title: "Antes de empezar", back: { step = 6 }, next: own ? "Empezar" : "Ver mi plan",
                     nextEnabled: accepted, total: total, onNext: save) {
                Module(background: Palette.cautionSoft) { Secondary(TextsKt.HEALTH_NOTICE, color: Palette.text) }
                Toggle("Lo he leído y entreno bajo mi responsabilidad", isOn: $accepted).font(.small)
            }
        }
    }

    private func goalText(_ title: String, _ text: String) -> some View {
        VStack(alignment: .leading, spacing: Space.inCard) {
            Text(title).font(.section).foregroundStyle(Palette.text)
            Secondary(text)
        }
    }

    @ViewBuilder private var raceFields: some View {
        Labeled(title: "Nombre de la carrera") {
            TextField("Maratón de Valencia", text: $raceName).accessibilityLabel("Nombre de la carrera").fieldBox()
        }
        ChipChoice(title: "Deporte", options: raceSports, selection: $raceSport)
        DatePicker("Fecha", selection: $raceDate, in: Date()..., displayedComponents: .date).font(.ui(.body, .semibold))
        Labeled(title: "Distancia en km (opcional)") {
            TextField("42,2", text: $distance).keyboardType(.decimalPad).accessibilityLabel("Distancia en km, opcional").fieldBox()
        }
        if raceSport == "running" { Toggle("Es por montaña (trail)", isOn: $trail).font(.ui(.body, .semibold)) }
        ChipChoice(title: "Prioridad", options: [("A", "Principal"), ("B", "Importante"), ("C", "Preparatoria")], selection: $priority)
    }

    private func groupTitle(_ text: String) -> some View {
        Text(text.uppercased()).font(.ui(.caption, .bold, relativeTo: .caption)).foregroundStyle(Palette.muted).padding(.leading, Space.tight).padding(.top, Space.tight)
    }
}
