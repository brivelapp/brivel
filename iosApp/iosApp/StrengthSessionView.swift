import SwiftUI
import Shared

// Sesión de fuerza a pantalla completa: Serie (una cada vez, números grandes) y Sesión (toda la sesión en tabla)

/// Figura del patrón de movimiento: cuerpo en el color del texto y, en verde, lo que trabaja.
struct ExerciseFigure: View {
    let pattern: String
    var size: CGFloat = 52

    var body: some View {
        if let figure = FiguresKt.FIGURES[pattern] {
            Canvas { context, canvas in
                let k = canvas.width / 48
                func draw(_ d: String, _ color: Color, _ width: CGFloat) {
                    for line in FiguresKt.polylines(path: d) {
                        var path = Path()
                        for (i, p) in line.enumerated() {
                            let point = CGPoint(x: CGFloat(truncating: p.first!) * k, y: CGFloat(truncating: p.second!) * k)
                            if i == 0 { path.move(to: point) } else { path.addLine(to: point) }
                        }
                        context.stroke(path, with: .color(color), style: StrokeStyle(lineWidth: width * k, lineCap: .round, lineJoin: .round))
                    }
                }
                draw(figure.body, Palette.text, 2.2)
                draw(figure.work, Palette.ok, 3)
                let head = CGRect(x: (CGFloat(figure.headX) - 3) * k, y: (CGFloat(figure.headY) - 3) * k, width: 6 * k, height: 6 * k)
                context.stroke(Path(ellipseIn: head), with: .color(Palette.text), lineWidth: 2.2 * k)
            }
            .frame(width: size, height: size)
            .accessibilityHidden(true)
        }
    }
}

private func kgText(_ w: Double?) -> String { w.map { LiftsKt.kg(v: $0).replacingOccurrences(of: " kg", with: "") } ?? "Sin peso" }
private func amount(_ reps: Int, timed: Bool) -> String { timed ? FormatsKt.secondsText(seconds: Int32(reps)) : "\(reps)" }
private func setText(_ s: LoggedSet, timed: Bool) -> String {
    (s.weightKg.map { "\(kgText($0.doubleValue)) × " } ?? "") + amount(Int(s.reps), timed: timed)
}
private func effort(_ rir: Int) -> String { rir == 0 ? "Hasta no poder más" : "Termina con \(rir) en reserva" }
private func clock(_ s: Int) -> String { String(format: "%d:%02d", s / 60, s % 60) }

/// El número de la serie en la tabla y, si tiene tipo (SET_KINDS), su letra: «1 C».
private func setMark(_ n: Int, _ kind: String?) -> String {
    guard let kind, let name = DataKt.SET_KINDS[kind] else { return "\(n)" }
    return "\(n) \(name.prefix(1))"
}

/// Lo mismo para VoiceOver, con el nombre entero: «Serie 1, calentamiento».
private func setSpoken(_ n: Int, _ kind: String?) -> String {
    guard let kind, let name = DataKt.SET_KINDS[kind] else { return "Serie \(n)" }
    return "Serie \(n), \(name.lowercased())"
}

struct StrengthSessionView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dynamicTypeSize) private var typeSize
    let date: String
    let close: () -> Void
    @State private var mode = "set"
    @State private var current = -1  // -1: aún sin colocar en la primera serie que falta
    @State private var setNo = 1
    @State private var logged: (StrengthExercise, LoggedSet)? = nil  // la serie recién apuntada, en el descanso
    @State private var restDone = 0  // sube al terminar cada descanso: vibración
    // Tras "Serie hecha", el descanso a pantalla; al abrir una serie de la tabla, la serie y el descanso abajo
    @State private var restView = false
    @Environment(\.scenePhase) private var phase
    @State private var notifyDenied = false
    @State private var notifyOk = true  // se puede avisar al acabar el descanso con la app cerrada
    @State private var picking = false  // entreno libre: eligiendo un ejercicio que añadir
    @State private var confirmDiscard = false
    @State private var removing: String?  // ejercicio con series que se va a quitar
    @State private var adding = false  // «Otra serie»: una de más en un ejercicio ya acabado

    var body: some View {
        let _ = model.version
        if let screen = model.core.strengthScreen(date: date) {
            let exercises = screen.exercises
            // El descanso lo guarda el núcleo (Rest.kt, UX T4): vuelve al abrir la app y «Deshacer» lo devuelve con la serie
            let rest = model.core.rest(date: date)
            VStack(spacing: 0) {
                VStack(spacing: 12) {
                    HStack {
                        Button(action: close) { Glyph(name: "chevron_left", size: 24) }
                            .frame(minWidth: 44, minHeight: 44).accessibilityLabel("Cerrar la sesión")
                        let title = Text(screen.title).font(.ui(18, .heavy, relativeTo: .headline))
                        let counter = Text("\(exercises.reduce(0) { $0 + $1.done.count })/\(exercises.reduce(0) { $0 + Int($1.sets) }) series")
                            .font(.mono(13, relativeTo: .caption)).foregroundStyle(Palette.muted)
                        // Con el texto de accesibilidad, el contador debajo del título: al lado se recortaba a «0/5 seri…»
                        if typeSize.isAccessibilitySize {
                            VStack(alignment: .leading, spacing: 2) { title; counter }
                            Spacer(minLength: 0)
                        } else {
                            title.layoutPriority(1)
                            Spacer(minLength: 8)
                            counter.lineLimit(1).minimumScaleFactor(0.5)
                        }
                    }
                    Segmented(options: [("set", "Serie"), ("session", "Sesión")], selected: mode) { mode = $0 }
                }.padding(.horizontal, 18).padding(.top, 12)
                TimelineView(.periodic(from: .now, by: 0.25)) { timeline in
                    let left = rest.map { max(0, Int(ceil(Double($0.endsAt) / 1000 - timeline.date.timeIntervalSince1970))) } ?? 0
                    VStack(spacing: 0) {
                        ScrollView {
                            VStack(alignment: .leading, spacing: 14) {
                                content(exercises, other: screen.other, notes: screen.notes, rest: rest, left: left, free: screen.free)
                            }.padding(.horizontal, 18).padding(.vertical, 14)
                        }
                        .keyboardDone()
                        if let rest, left > 0, mode == "session" || !restView { RestBar(left: left, total: Int(rest.seconds)) }
                    }
                }
            }
            .background(Palette.bg.ignoresSafeArea())
            .accessibilityAction(.escape, close)  // el gesto de escape de VoiceOver cierra, como «‹» (UX-R10i-017)
            .sensoryFeedback(.success, trigger: restDone)
            // Al acabar el descanso con la sesión delante: vibra y lo dice el aviso, también a VoiceOver (R4 P-04 B, R9)
            .task(id: rest?.endsAt) {
                guard let end = rest?.endsAt else { return }
                let wait = Double(end) / 1000 - Date().timeIntervalSince1970
                guard wait > 0 else { return }
                try? await Task.sleep(for: .seconds(wait))
                // Saltado, deshecho o cambiado entretanto, o de vuelta mucho después (ya avisó la notificación): nada
                guard !Task.isCancelled, model.core.rest(date: date)?.endsAt == end,
                      Date().timeIntervalSince1970 - Double(end) / 1000 < 2 else { return }
                restDone += 1
                model.show(RestKt.REST_DONE)
            }
            // La pantalla no se apaga entre series
            .onAppear {
                UIApplication.shared.isIdleTimerDisabled = true
                if current < 0 {
                    // Donde se dejó: la serie que toca tras la última apuntada y, si sigue, su descanso (R4 P-05)
                    if let next = model.core.resumeSet(date: date) {
                        current = Int(next.exercise)
                        setNo = Int(next.set)
                    } else {
                        current = max(0, exercises.firstIndex { $0.done.count < Int($0.sets) } ?? 0)
                        setNo = (exercises.indices.contains(current) ? exercises[current].done.count : 0) + 1
                    }
                    if let rest, let ex = exercises.first(where: { $0.name == rest.exercise }), let s = ex.done.first(where: { $0.set == rest.set }) {
                        logged = (ex, s)  // su valoración sigue a mano tras cerrar la app
                    }
                    restView = rest.map { Double($0.endsAt) / 1000 > Date().timeIntervalSince1970 } ?? false
                }
            }
            .onDisappear { UIApplication.shared.isIdleTimerDisabled = false; RestAlert.cancel() }
            // Con la app tapada o cerrada, el iPhone avisa al acabar el descanso; al volver, el aviso pendiente se quita. También
            // en `.inactive`: una llamada en banner no pasa la app a segundo plano
            .onChange(of: phase) { _, p in
                if p == .active {
                    RestAlert.cancel()
                } else if let r = model.core.rest(date: date), Double(r.endsAt) / 1000 > Date().timeIntervalSince1970 {
                    RestAlert.schedule(at: Date(timeIntervalSince1970: Double(r.endsAt) / 1000), date: date)
                }
            }
            // «Deshacer» de «Serie hecha» (o una sincronización) quitó la serie apuntada: se vuelve a ella, sin descanso (R4 P-02)
            .onChange(of: model.version) { _, _ in
                guard case let (ex, s)? = logged else { return }
                let fresh = model.core.strengthScreen(date: date)?.exercises ?? []
                guard let i = fresh.firstIndex(where: { $0.name == ex.name }), !fresh[i].done.contains(where: { $0.set == s.set }) else { return }
                current = i
                setNo = Int(s.set)
                logged = nil
                restView = false
                adding = false
            }
            .task { notifyOk = await RestAlert.allowed() }
            .sheet(isPresented: $picking) {
                ExercisePicker { name in
                    restView = false
                    edit { try model.core.addWorkoutExercise(name: name) }
                }
            }
            .confirmationDialog("¿Quitar \(removing ?? "") y sus series de hoy?",
                                isPresented: Binding(get: { removing != nil }, set: { if !$0 { removing = nil } }), titleVisibility: .visible) {
                Button("Quitar", role: .destructive) {
                    if let name = removing { edit("Ejercicio quitado") { try model.core.removeWorkoutExercise(name: name) } }
                    removing = nil
                }
            }
            // Descartar borra también las series apuntadas hoy en ese entreno: se pregunta antes
            .confirmationDialog("¿Descartar el entreno de hoy?", isPresented: $confirmDiscard, titleVisibility: .visible) {
                Button("Descartar", role: .destructive) {
                    model.run("Entreno descartado: hoy vuelve a tu plan") { model.core.discardWorkout() }
                    close()
                }
            } message: { Text("Se borran también las series que has apuntado en él.") }
        } else {
            Color.clear.onAppear(perform: close)
        }
    }

    @ViewBuilder
    private func content(_ exercises: [StrengthExercise], other: [String], notes: String?, rest: RestState?, left: Int, free: Bool) -> some View {
        let e = exercises.indices.contains(current) ? exercises[current] : nil
        let pending = exercises.firstIndex { $0.done.count < Int($0.sets) }
        if free && exercises.isEmpty {
            Module { Secondary("Tu entreno está vacío. Añade el primer ejercicio y apunta cada serie.") }
        } else if mode == "session" {
            if let notes { Secondary(notes) }  // calentamiento y esfuerzo, como en la tarjeta de Hoy
            ForEach(Array(exercises.enumerated()), id: \.offset) { i, ex in
                SessionRows(e: ex, isCurrent: i == current, currentSet: setNo, controls: free ? FreeControls(
                    canRemoveSet: Int(ex.sets) > max(1, ex.done.count),
                    linked: i > 0 ? (ex.superset != nil && exercises[i - 1].superset == ex.superset) : nil,
                    addSet: { more(ex, i, free: true) },
                    removeSet: { edit { try model.core.changeWorkoutSets(name: ex.name, delta: -1) } },
                    remove: {
                        // Sin series se puede deshacer y el aviso es el del núcleo («…: quitado del entreno»); con series, se pregunta
                        if ex.done.isEmpty { edit { try model.core.removeWorkoutExercise(name: ex.name) } } else { removing = ex.name }
                    },
                    link: { on in edit { try model.core.linkWorkoutExercise(name: ex.name, linked: on) } }) : nil,
                    more: free ? nil : { more(ex, i, free: false) }
                ) { set in current = i; setNo = set; mode = "set"; restView = false }
            }
        } else if let rest, left > 0, restView {
            if !notifyOk {
                Button("Avisarme al acabar el descanso si salgo de la app") {
                    Task { notifyOk = (try? await Reminders.requestAccess()) == true
                        notifyDenied = !notifyOk
                    }
                }.font(.ui(14, .bold)).buttonStyle(TextActionStyle()).notificationsDeniedAlert($notifyDenied)
            }
            // ±15 s es otra acción: quita el «Deshacer» de la serie, que sigue teniendo «Borrar la serie» (T4 §1.2)
            RestView(left: left, total: Int(rest.seconds), e: e, setNo: setNo, logged: logged,
                     adjust: { s in model.run { model.core.adjustRest(seconds: Int32(s)) } },
                     skip: { model.run { model.core.skipRest() } },
                     remove: remove,
                     rate: { rir in
                         guard case let (ex, s)? = logged else { return }
                         model.run { try model.core.logSet(date: date, exercise: ex.name, set: s.set, weightKg: s.weightKg, reps: s.reps, rir: KotlinInt(int: Int32(rir)), kind: s.kind) }
                         logged = (ex, LoggedSet(set: s.set, weightKg: s.weightKg, reps: s.reps, rir: KotlinInt(int: Int32(rir)), kind: s.kind))
                     })
        } else if let e, adding || !(setNo > Int(e.sets) && pending == nil) {
            SetView(e: e, setNo: setNo, next: exercises.indices.contains(current + 1) ? exercises[current + 1] : nil,
                    swap: !free && model.core.canSwapExercises(date: date) && e.done.isEmpty ? { (r: String) in
                        model.run("Ejercicio cambiado") { try model.core.swapExercise(date: date, current: e.name, replacement: r) }
                    } : nil,
                    restOver: left == 0 ? rest?.endsAt : nil, remove: { remove(e, setNo) }) { weight, reps, kind in
                save(e, weight: weight, reps: reps, kind: kind)
            }.id("\(e.name)-\(setNo)-\(e.done.count)")  // apuntada, deshecha o borrada, la serie se vuelve a pintar desde cero
        } else {
            Finished(other: other, close: close)
        }
        // Tras acabar un ejercicio, la serie de más: ya ha pasado al siguiente o a «Sesión completa»
        if mode == "set", !adding, let name = logged?.0.name, let i = exercises.firstIndex(where: { $0.name == name }),
           exercises[i].done.count >= Int(exercises[i].sets) {
            Button("Otra serie de \(name)") { more(exercises[i], i, free: free) }.font(.ui(14, .bold)).buttonStyle(TextActionStyle())
        }
        if free {
            FitRow(spacing: 16) {
                Button("Añadir ejercicio") { picking = true }.buttonStyle(SecondaryStyle())
                if mode == "session" {
                    Button("Descartar el entreno") { confirmDiscard = true }.font(.ui(14, .bold)).buttonStyle(TextActionStyle())
                }
            }
        }
    }

    /// La serie que toca según el núcleo (alterna las superseries); sin ninguna, la sesión completa.
    @discardableResult
    private func goNext(_ from: Int) -> Bool {
        if let next = model.core.nextSet(date: date, current: Int32(from)) {
            current = Int(next.exercise)
            setNo = Int(next.set)
            return true
        }
        let fresh = model.core.strengthScreen(date: date)?.exercises ?? []
        current = max(0, min(from, fresh.count - 1))
        setNo = (fresh.indices.contains(from) ? Int(fresh[from].sets) : 0) + 1
        return false
    }

    /// Entreno libre: cada cambio vuelve a buscar la serie que toca (puede haber una nueva, o haberse ido la actual).
    private func edit(_ success: String? = nil, _ block: () throws -> Void) {
        model.run(success, block)
        goNext(current)
    }

    /// Una serie de más en el ejercicio `i` (en el libre, también en su lista de series); se apunta en la vista Serie.
    private func more(_ ex: StrengthExercise, _ i: Int, free: Bool) {
        if free { model.run { try model.core.changeWorkoutSets(name: ex.name, delta: 1) } }
        current = i; setNo = ex.done.count + 1; adding = true; mode = "set"; restView = false
    }

    private func save(_ e: StrengthExercise, weight: Double?, reps: Int, kind: String?) {
        let previousRir = e.done.first { Int($0.set) == setNo }?.rir
        let editing = e.done.contains { Int($0.set) == setNo }
        let kg = weight.map { KotlinDouble(double: $0) }
        // Una serie nueva la apunta setDone, que empieza el descanso si toca (en una superserie, al acabar la ronda) y se
        // deshace; corregir una ya apuntada es logSet, que no toca el descanso
        let ok = model.run {
            if editing {
                try model.core.logSet(date: date, exercise: e.name, set: Int32(setNo), weightKg: kg, reps: Int32(reps), rir: previousRir, kind: kind)
            } else {
                try model.core.setDone(date: date, exercise: e.name, set: Int32(setNo), weightKg: kg, reps: Int32(reps), kind: kind)
            }
        }
        guard ok else { return }  // «Revisa el peso…»: el aviso lo dice y la serie sigue en pantalla
        logged = (e, LoggedSet(set: Int32(setNo), weightKg: kg, reps: Int32(reps), rir: previousRir, kind: kind))
        adding = false
        goNext(current)
        if !editing { restView = model.core.rest(date: date) != nil }
    }

    /// «Borrar la serie»: el camino fijo, sin límite de tiempo, de «Deshacer» (decisión 1 del director); sigue por la que toca.
    private func remove(_ ex: StrengthExercise, _ set: Int) {
        let i = model.core.strengthScreen(date: date)?.exercises.firstIndex { $0.name == ex.name } ?? current
        model.run { model.core.deleteSet(date: date, exercise: ex.name, set: Int32(set)) }
        logged = nil
        restView = false
        adding = false
        goNext(i)
    }
}

/// Entreno libre: lo que se puede hacer con un ejercicio desde la tabla de la sesión.
private struct FreeControls {
    let canRemoveSet: Bool
    let linked: Bool?  // nil: es el primero y no tiene anterior
    let addSet: () -> Void
    let removeSet: () -> Void
    let remove: () -> Void
    let link: (Bool) -> Void
}

private struct SetView: View {
    @EnvironmentObject var model: AppModel
    let e: StrengthExercise
    let setNo: Int
    let next: StrengthExercise?
    let swap: ((String) -> Void)?
    let restOver: Int64?  // cuándo acabó el descanso, si acabó hace poco: «Descanso terminado hace 1:40»
    let remove: () -> Void  // «Borrar la serie» al corregir una ya apuntada
    let done: (Double?, Int, String?) -> Void
    @State private var sheet: String?  // "card" o "swap"
    @State private var weight: Double?
    @State private var reps: Int
    @State private var kind: String?  // tipo de serie (SET_KINDS); nil: normal
    @State private var typing = false
    @State private var typed = ""

    init(e: StrengthExercise, setNo: Int, next: StrengthExercise?, swap: ((String) -> Void)?, restOver: Int64?, remove: @escaping () -> Void,
         done: @escaping (Double?, Int, String?) -> Void) {
        self.e = e; self.setNo = setNo; self.next = next; self.swap = swap; self.restOver = restOver; self.remove = remove; self.done = done
        let today = e.done.first { Int($0.set) == setNo }
        let previous = e.previous.first { Int($0.set) == setNo }
        // El peso de partida: al corregir, el de esa serie; si no, el de la última serie de trabajo de hoy, el propuesto
        // o el de la última vez
        let lastToday = e.done.last { $0.kind != "warmup" && $0.kind != "drop" }
        let startWeight = lastToday?.weightKg?.doubleValue ?? e.weightKg?.doubleValue ?? previous?.weightKg?.doubleValue
        _weight = State(initialValue: today != nil ? today?.weightKg?.doubleValue : startWeight)
        _kind = State(initialValue: today?.kind)
        // Con el mismo peso, las repeticiones de la última vez; si cambia el peso, el mínimo del rango (progresión doble)
        let samePrevious = previous.flatMap { $0.weightKg?.doubleValue == e.weightKg?.doubleValue ? Int($0.reps) : nil }
        _reps = State(initialValue: today.map { Int($0.reps) } ?? samePrevious ?? Int(e.repsLow))
    }

    var body: some View {
        let today = e.done.first { Int($0.set) == setNo }
        let previous = e.previous.first { Int($0.set) == setNo }
        HStack(spacing: 6) {
            ForEach(1...max(Int(e.sets), e.done.count), id: \.self) { n in
                Capsule().fill(e.done.contains { Int($0.set) == n } ? Palette.ok : Palette.chip).frame(height: 5)
            }
        }
        // Al volver con el descanso ya pasado, hace cuánto acabó (R4 P-04); el núcleo dice hasta cuándo se enseña
        if today == nil, let end = restOver {
            TimelineView(.periodic(from: .now, by: 1)) { t in
                if let text = RestKt.restOverText(secondsAgo: Int32((t.date.timeIntervalSince1970 - Double(end) / 1000).rounded(.down))) {
                    Secondary(text)
                }
            }
        }
        HStack(alignment: .top, spacing: 12) {
            ExerciseFigure(pattern: e.pattern).frame(width: 64, height: 64)
                .background(Palette.band).clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            VStack(alignment: .leading, spacing: 2) {
                Text(e.name).font(.ui(22, .heavy, relativeTo: .title2))
                Secondary("Serie \(setNo) de \(max(Int(e.sets), setNo)) · \(e.repsLow)–\(e.repsHigh) \(e.timed ? "segundos" : "repeticiones")")
                if let rir = e.rir { Text(effort(Int(rir.int32Value))).font(.ui(14, .bold)) }
                if let original = e.original { Secondary("En lugar de \(original)") }
                if let superset = e.superset { Secondary("Superserie \(superset): alterna sus ejercicios y descansa al acabar la ronda") }
            }
        }
        FitRow(spacing: 16) {
            // El historial va delante en la ficha: el enlace lo dice si ya lo has hecho (R3b C6)
            Button(e.previous.isEmpty && e.done.isEmpty ? "Cómo se hace" : "Cómo se hace · Tu historial") { sheet = "card" }
                .font(.ui(14, .bold)).buttonStyle(TextActionStyle())
            if swap != nil { Button("Cambiar ejercicio") { sheet = "swap" }.font(.ui(14, .bold)).buttonStyle(TextActionStyle()) }
        }
        .sheet(isPresented: Binding(get: { sheet != nil }, set: { if !$0 { sheet = nil } })) {
            ExerciseSheet(name: e.name, original: e.original, onSwap: sheet == "swap" ? swap : nil)
        }
        if let s = e.suggestion {
            Text(s).font(.small).frame(maxWidth: .infinity, alignment: .leading).padding(12)
                .background(Palette.okSoft).clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        }
        let kgStepper = Stepper(label: "kg", value: kgText(weight), onTap: { typed = weight.map { kgText($0) } ?? ""; typing = true },
                                minus: { weight = weight.flatMap { $0 - 2.5 > 0 ? $0 - 2.5 : nil } }, plus: { weight = (weight ?? 0) + 2.5 })
        let repsStepper = Stepper(label: e.timed ? "segundos" : "repeticiones", value: amount(reps, timed: e.timed),
                                  minus: { reps = max(1, reps - (e.timed ? 5 : 1)) }, plus: { reps = min(600, reps + (e.timed ? 5 : 1)) })
        ViewThatFits(in: .horizontal) {
            HStack(spacing: 12) { kgStepper; repsStepper }.fixedSize(horizontal: false, vertical: true)
            VStack(spacing: 12) { kgStepper; repsStepper }
        }
        .alert("Peso", isPresented: $typing) {
            TextField("kg", text: $typed).keyboardType(.decimalPad)
            Button("Guardar") {
                let v = Double(typed.replacingOccurrences(of: ",", with: "."))
                weight = v.flatMap { (0.5...500).contains($0) ? $0 : nil }
            }
            Button("Cancelar", role: .cancel) {}
        } message: { Text("Vacío: con tu peso corporal.") }
        if e.barbell, let w = weight, let plates = model.core.plates(weightKg: w) { Secondary(plates) }
        // Tipo de serie: las de calentamiento y las descendentes se suman a las del plan y no cuentan para subir el peso
        ChipChoice(title: "Tipo de serie", options: [(String?.none, "Normal")] + DataKt.SET_KIND_KEYS.map { (String?.some($0), DataKt.SET_KINDS[$0] ?? $0) }, selection: $kind)
        Button { done(weight, reps, kind) } label: { Text(today != nil ? "Guardar cambio" : "Serie hecha").frame(maxWidth: .infinity) }
            .buttonStyle(PrimaryStyle())
        if today != nil { Button("Borrar la serie", action: remove).font(.ui(14, .bold)).buttonStyle(TextActionStyle()) }
        if today == nil, let previous { Secondary("La última vez: \(setText(previous, timed: e.timed))") }
        if let next {
            (Text("Después: ").foregroundColor(Palette.muted) + Text(next.name).bold()).font(.small).padding(.top, 6)
        }
    }
}

private struct Stepper: View {
    let label: String
    let value: String
    var onTap: (() -> Void)? = nil
    let minus: () -> Void
    let plus: () -> Void

    var body: some View {
        VStack(spacing: 6) {
            Secondary(label).lineLimit(1)
            // Misma altura con "Sin peso" que con un número, para que las dos tarjetas queden parejas
            Text(value).font(.mono(value.count > 5 ? 26 : 38, .semibold, relativeTo: .largeTitle)).lineLimit(1).minimumScaleFactor(0.4)
                .frame(minHeight: 48)
                .onTapGesture { onTap?() }
                .accessibilityAddTraits(onTap != nil ? .isButton : [])
                .accessibilityHint(onTap != nil ? "Escribir el peso" : "")
            HStack(spacing: 8) {
                StepButton(text: "−", label: "Menos \(label)", action: minus)
                StepButton(text: "+", label: "Más \(label)", action: plus)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity).padding(.vertical, 14).padding(.horizontal, 10)
        .background(Palette.surface).clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
    }
}

private struct StepButton: View {
    let text: String
    let label: String
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(text).font(.ui(22, .bold)).frame(width: 56, height: 48).glass(Palette.chip, in: Capsule())
        }.buttonStyle(.plain).accessibilityLabel(label)
    }
}

private struct RestView: View {
    let left: Int
    let total: Int
    let e: StrengthExercise?
    let setNo: Int
    let logged: (StrengthExercise, LoggedSet)?
    let adjust: (Int) -> Void
    let skip: () -> Void
    let remove: (StrengthExercise, Int) -> Void
    let rate: (Int) -> Void

    var body: some View {
        ZStack {
            Circle().stroke(Palette.chip, lineWidth: 14)
            Circle().trim(from: 0, to: CGFloat(left) / CGFloat(max(total, 1)))
                .stroke(Palette.ok, style: StrokeStyle(lineWidth: 14, lineCap: .round)).rotationEffect(.degrees(-90))
            VStack(spacing: 2) {
                Text(clock(left)).font(.mono(44, .semibold, relativeTo: .largeTitle)).lineLimit(1).minimumScaleFactor(0.4)
                Secondary("descanso de \(clock(total))").lineLimit(1).minimumScaleFactor(0.5)
            }
            .padding(.horizontal, 28)
        }
        .frame(width: 220, height: 220).frame(maxWidth: .infinity).padding(.top, 8)
        .accessibilityElement(children: .combine)
        FitRow(spacing: 10) {
            // fixedSize: en el Pro Max la fila los apretaba y «Saltar» se partía en «Salta / r»; si no caben enteros, FitRow
            // los pone en columna (lámina descanso, CI 48318429318)
            Button("−15 s") { adjust(-15) }.buttonStyle(SecondaryStyle()).fixedSize()
            Button("+15 s") { adjust(15) }.buttonStyle(SecondaryStyle()).fixedSize()
            Button("Saltar", action: skip).buttonStyle(SecondaryStyle()).fixedSize()
        }.frame(maxWidth: .infinity)
        if case let (ex, s)? = logged {
            Module(background: Palette.okSoft) {
                Secondary("\(ex.name) · serie \(s.set) apuntada")
                Text(setText(s, timed: ex.timed)).font(.ui(16, .bold))
                // El camino fijo de «Deshacer», sin límite de tiempo (R4 P-02)
                Button("Borrar la serie") { remove(ex, Int(s.set)) }.font(.ui(14, .bold)).buttonStyle(TextActionStyle())
                // Opcional: con lo que te quedaba, Brivel no sube el peso si fuiste más cerca del fallo de lo indicado
                if ex.rir != nil {
                    Secondary("¿Cuántas más podías hacer?")
                    HStack(spacing: 8) {
                        ForEach(0...4, id: \.self) { n in
                            let on = s.rir?.intValue == n
                            Button { rate(n) } label: {
                                Text(n == 4 ? "4+" : "\(n)").font(.mono(16, .semibold)).frame(maxWidth: .infinity, minHeight: 44)
                                    .foregroundStyle(on ? Palette.onOk : Palette.text)
                                    .glass(on ? Palette.ok : Palette.surface, tint: on ? Palette.ok : nil, in: Capsule())
                            }
                            .buttonStyle(.plain).accessibilityLabel("Me quedaban \(n == 4 ? "4 o más" : "\(n)")")
                            .accessibilityAddTraits(on ? .isSelected : [])
                        }
                    }
                }
            }
        }
        if let e {
            Module {
                Secondary("Ahora")
                Text("\(e.name) · serie \(setNo)").font(.ui(16, .bold))
                if let s = e.done.first(where: { Int($0.set) == setNo }) ?? e.previous.first(where: { Int($0.set) == setNo }) {
                    Secondary("La última vez: \(setText(s, timed: e.timed))")
                }
            }
        }
    }
}

private struct RestBar: View {
    let left: Int
    let total: Int
    var body: some View {
        HStack(spacing: 12) {
            Text("Descanso").font(.ui(16, .bold)).foregroundStyle(Palette.bg)
            GeometryReader { g in
                ZStack(alignment: .leading) {
                    Capsule().fill(Palette.muted)
                    Capsule().fill(Palette.ok).frame(width: g.size.width * CGFloat(left) / CGFloat(max(total, 1)))
                }
            }.frame(height: 6)
            Text(clock(left)).font(.mono(17, .semibold)).foregroundStyle(Palette.bg)
        }
        .padding(.horizontal, 18).padding(.vertical, 12).background(Palette.text).clipShape(Capsule())
        .padding(.horizontal, 18).padding(.vertical, 12)
    }
}

/// Un ejercicio en la vista Sesión: una fila por serie con la última vez, lo de hoy y la serie actual marcada.
private struct SessionRows: View {
    let e: StrengthExercise
    let isCurrent: Bool
    let currentSet: Int
    var controls: FreeControls? = nil
    var more: (() -> Void)? = nil  // «Otra serie» fuera del entreno libre
    let open: (Int) -> Void

    var body: some View {
        Module {
            HStack {
                Text(e.name).font(.ui(15, .bold))
                Spacer()
                Text("\(e.done.count)/\(e.sets)").font(.mono(13)).foregroundStyle(Palette.muted)
            }
            if let superset = e.superset { Source(text: "Superserie \(superset)") }
            Grid(horizontalSpacing: 6, verticalSpacing: 8) {
                GridRow {
                    ForEach(["SERIE", "ANTERIOR", e.timed ? "PESO" : "kg", e.timed ? "s" : "REPS", ""], id: \.self) {
                        Text($0).font(.ui(11, .semibold)).foregroundStyle(Palette.muted).lineLimit(1).minimumScaleFactor(0.6).gridColumnAlignment(.leading)
                    }
                }
                ForEach(1...max(Int(e.sets), e.done.count), id: \.self) { n in
                    let today = e.done.first { Int($0.set) == n }
                    let before = e.previous.first { Int($0.set) == n }
                    let now = isCurrent && n == currentSet && today == nil
                    GridRow {
                        // La letra del tipo de serie (C, D o F) junto al número; VoiceOver lee el nombre entero
                        Text(setMark(n, today?.kind)).font(.mono(15)).accessibilityLabel(setSpoken(n, today?.kind))
                        Text(before.map { setText($0, timed: e.timed) } ?? "—").font(.mono(13)).foregroundStyle(Palette.muted).lineLimit(1).minimumScaleFactor(0.6)
                        Cell(text: today.map { kgText($0.weightKg?.doubleValue) } ?? "—", done: today != nil, now: now)
                        Cell(text: today.map { amount(Int($0.reps), timed: e.timed) } ?? "—", done: today != nil, now: now)
                        Glyph(name: "check", size: 16, color: today != nil ? Palette.onOk : Palette.muted)
                            .frame(width: 30, height: 30).background(today != nil ? Palette.ok : Palette.chip)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { open(n) }
                    .accessibilityElement(children: .combine)
                    .accessibilityAddTraits(.isButton)
                    .accessibilityHint("Abrir la serie \(n)")
                }
            }
            if controls == nil, let more {
                Button("Otra serie", action: more).font(.ui(14, .bold)).buttonStyle(TextActionStyle())
            }
            if let c = controls {
                FitRow(spacing: 16) {
                    Button("Otra serie", action: c.addSet).font(.ui(14, .bold)).buttonStyle(TextActionStyle())
                    if c.canRemoveSet { Button("Una serie menos", action: c.removeSet).font(.ui(14, .bold)).buttonStyle(TextActionStyle()) }
                    Button("Quitar", action: c.remove).font(.ui(14, .bold)).buttonStyle(TextActionStyle()).accessibilityLabel("Quitar \(e.name)")
                }
                if let linked = c.linked {
                    Toggle("En superserie con el anterior", isOn: Binding(get: { linked }, set: c.link)).font(.small)
                }
            }
        }
    }
}

private struct Cell: View {
    let text: String
    let done: Bool
    let now: Bool
    var body: some View {
        Text(text).font(.mono(text.count > 5 ? 11 : 13)).foregroundStyle(done ? Palette.text : Palette.muted).lineLimit(1).minimumScaleFactor(0.6)
            .frame(maxWidth: .infinity).padding(.vertical, 6)
            .background(done ? Palette.okSoft : now ? Palette.surface : Palette.chip)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 10, style: .continuous).stroke(now ? Palette.ok : .clear, lineWidth: 2))
    }
}

private struct Finished: View {
    let other: [String]
    let close: () -> Void
    var body: some View {
        Module(background: Palette.okSoft) {
            HStack(spacing: 8) { Glyph(name: "check", size: 22, color: Palette.ok); Text("Sesión completa").font(.section) }
            Secondary("Queda apuntada: la próxima vez Brivel te propone el peso con estas series.")
            ForEach(other, id: \.self) { Secondary($0) }
            Button(action: close) { Text("Terminar").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
        }
    }
}
