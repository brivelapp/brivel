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

/// Lo que queda de descanso en segundos, como `useLeft` en la web.
private func secondsLeft(_ end: Int64, _ now: Date) -> Int { max(0, Int(ceil(Double(end) / 1000 - now.timeIntervalSince1970))) }

/// El peso escrito en la tarjeta, en kg; vacío, 0 o lo que no sea un número: sin peso (con tu peso corporal).
private func weightOf(_ typed: String) -> Double? {
    Double(typed.replacingOccurrences(of: ",", with: ".")).flatMap { $0 > 0 ? $0 : nil }
}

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
    // Lo que se apunta en la serie vive aquí, no en SetView: «Serie hecha» está en la barra de acción, fuera del
    // desplazamiento (R3b C2). Lo tecleado manda mientras sea de esta serie; si no, valen los valores de partida
    @State private var logging: Logging?
    // El tiempo del entreno (StrengthFlow.kt): corre con la sesión a la vista y se para al salir
    @State private var training: String?
    @State private var ending = false  // «¿Terminas aquí?»
    @State private var leave: (() -> Void)?  // lo elegido en esa hoja, cuando ya se ha cerrado

    /// Cerrar antes de guardar: así el aviso con «Deshacer» es el último y se queda a la vista.
    private func finish() { close(); model.run { try model.core.finishTraining(date: date) } }

    /// «Terminar»: sin series, sale; con todas, las guarda; a medias, pregunta.
    private func end() {
        let none = model.core.strengthScreen(date: date)?.exercises.allSatisfy { $0.done.isEmpty } ?? true
        if training == nil || none { close() } else if model.core.strengthHalf(date: date) != nil {
            model.run { ending = true }  // otra acción: quita el aviso de la serie, que taparía la hoja
        } else { finish() }
    }

    /// Lo que se apunta de una serie, con la serie a la que pertenece.
    private struct Logging {
        var key: String  // ejercicio, serie y series apuntadas: al cambiar, vuelven los valores de partida
        var typed: String  // el peso escrito en la tarjeta, sin diálogo (R3b C2 B); vacío: sin peso
        var reps: Int
        var kind: String?  // tipo de serie (SET_KINDS); nil: normal
    }

    var body: some View {
        let _ = model.version
        if let screen = model.core.strengthScreen(date: date) {
            let exercises = screen.exercises
            // El descanso lo guarda el núcleo (Rest.kt, UX T4): vuelve al abrir la app y «Deshacer» lo devuelve con la serie
            let rest = model.core.rest(date: date)
            // El reloj y la barra del descanso se repintan solos (cada uno con su TimelineView); la sesión, no (R10i)
            let left = rest.map { secondsLeft($0.endsAt, Date()) } ?? 0
            let e = exercises.indices.contains(current) ? exercises[current] : nil
            let pending = exercises.firstIndex { $0.done.count < Int($0.sets) }
            let empty = screen.free && exercises.isEmpty
            let inRest = mode == "set" && !empty && rest != nil && left > 0 && restView
            let inSet = mode == "set" && !empty && !inRest && (e.map { adding || !(setNo > Int($0.sets) && pending == nil) } ?? false)
            let base = startOf(e, setNo)
            ScrollView {
                VStack(alignment: .leading, spacing: Space.cards) {
                    // Todo va dentro del desplazamiento salvo la barra: así la cabecera tampoco se queda fija con letra
                    // de accesibilidad (UX-R10i-002)
                    // En fila si cabe; con letra de accesibilidad, uno debajo de otro: se partían letra a letra
                    FitRow(spacing: Space.group) {
                        // «Terminar» (o «Cerrar», si ya estaba hecha), con su nombre a la vista, en las tres (decisión 2 del director, R3b C2, UX-R10i-017)
                        VStack(alignment: .leading, spacing: Space.hair) {
                            Text(screen.title).font(.ui(.headline, .heavy, relativeTo: .headline)).fixedSize(horizontal: false, vertical: true)
                            if let training { Text(training).font(.ui(.caption, .semibold, relativeTo: .caption)).foregroundStyle(Palette.ok) }
                        }.frame(maxWidth: .infinity, alignment: .leading)
                        Text("\(exercises.reduce(0) { $0 + $1.done.count })/\(exercises.reduce(0) { $0 + Int($1.sets) }) series")
                            .font(.mono(.caption, relativeTo: .caption)).foregroundStyle(Palette.muted).fixedSize()
                        Button(training == nil ? "Cerrar" : "Terminar", action: end).buttonStyle(SecondaryStyle(compact: true))
                    }
                    Segmented(options: [("set", "Serie"), ("session", "Sesión")], selected: mode) { mode = $0 }
                    content(exercises, other: screen.other, notes: screen.notes, rest: rest, left: left, free: screen.free,
                            e: e, empty: empty, inRest: inRest, inSet: inSet, base: base)
                }.padding(.horizontal, Space.screenX).padding(.vertical, Space.cards)
            }
            .keyboardDone()
            // La barra de acción, fija abajo en la zona del pulgar y fuera del desplazamiento (R3b C2, decisión 1 de Gabriel)
            .safeAreaInset(edge: .bottom) { bar(e, now: entered(base), rest: rest, left: left, inSet: inSet, inRest: inRest) }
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
                    // `-rest set` al lanzar (capturas del CI): la serie con el descanso en su barra, no el descanso a pantalla
                    restView = UserDefaults.standard.string(forKey: "rest") != "set"
                        && (rest.map { Double($0.endsAt) / 1000 > Date().timeIntervalSince1970 } ?? false)
                }
            }
            .onDisappear { UIApplication.shared.isIdleTimerDisabled = false; RestAlert.cancel(); model.bottomBar = 0 }
            // Con la app tapada o cerrada, el iPhone avisa al acabar el descanso; al volver, el aviso pendiente se quita. También
            // en `.inactive`: una llamada en banner no pasa la app a segundo plano
            .onChange(of: phase) { _, p in
                if p == .active {
                    RestAlert.cancel()
                } else if let r = model.core.rest(date: date), Double(r.endsAt) / 1000 > Date().timeIntervalSince1970 {
                    RestAlert.schedule(at: Date(timeIntervalSince1970: Double(r.endsAt) / 1000), date: date,
                                       exercise: exercises.indices.contains(current) ? exercises[current].name : nil, set: setNo)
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
            .task {
                model.core.beginTraining(date: date)
                while !Task.isCancelled {
                    training = model.core.trainingText(date: date)
                    try? await Task.sleep(for: .seconds(10))
                }
            }
            .sheet(isPresented: $ending, onDismiss: { leave?(); leave = nil }) {
                StrengthEndSheet(text: model.core.strengthHalf(date: date)?.endText ?? "", finish: { leave = finish }, later: { leave = close })
            }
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
    private func content(_ exercises: [StrengthExercise], other: [String], notes: String?, rest: RestState?, left: Int, free: Bool,
                         e: StrengthExercise?, empty: Bool, inRest: Bool, inSet: Bool, base: Logging) -> some View {
        if empty {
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
        } else if inRest, let rest {
            if !notifyOk {
                Button("Avisarme al acabar el descanso si salgo de la app") {
                    Task { notifyOk = (try? await Reminders.requestAccess()) == true
                        notifyDenied = !notifyOk
                    }
                }.buttonStyle(TextActionStyle()).notificationsDeniedAlert($notifyDenied)
            }
            // −15 s, +15 s y «Saltar» van en la barra de acción (§1.2); ±15 s es otra acción y quita el «Deshacer» de la
            // serie, que sigue teniendo «Borrar la serie» (T4 §1.2)
            RestView(end: rest.endsAt, total: Int(rest.seconds), e: e, setNo: setNo, logged: logged,
                     remove: remove,
                     rate: { rir in
                         guard case let (ex, s)? = logged else { return }
                         model.run { try model.core.logSet(date: date, exercise: ex.name, set: s.set, weightKg: s.weightKg, reps: s.reps, rir: KotlinInt(int: Int32(rir)), kind: s.kind) }
                         logged = (ex, LoggedSet(set: s.set, weightKg: s.weightKg, reps: s.reps, rir: KotlinInt(int: Int32(rir)), kind: s.kind))
                     })
        } else if inSet, let e {
            SetView(e: e, setNo: setNo, next: exercises.indices.contains(current + 1) ? exercises[current + 1] : nil,
                    swap: !free && model.core.canSwapExercises(date: date) && e.done.isEmpty ? { (r: String) in
                        model.run("Ejercicio cambiado") { try model.core.swapExercise(date: date, current: e.name, replacement: r) }
                    } : nil,
                    restOver: left == 0 ? rest?.endsAt : nil, remove: { remove(e, setNo) },
                    typed: field(base, \.typed), reps: field(base, \.reps), kind: field(base, \.kind))
                .id("\(e.name)-\(setNo)-\(e.done.count)")  // apuntada, deshecha o borrada, la serie se vuelve a pintar desde cero
        } else {
            Finished(other: other, close: end)
        }
        // «Otra serie de …» y «Añadir ejercicio» van antes de la barra de acción, nunca debajo (§1 punto 12)
        // Tras acabar un ejercicio, la serie de más: ya ha pasado al siguiente o a «Sesión completa»
        if mode == "set", !adding, let name = logged?.0.name, let i = exercises.firstIndex(where: { $0.name == name }),
           exercises[i].done.count >= Int(exercises[i].sets) {
            Button("Otra serie de \(name)") { more(exercises[i], i, free: free) }.buttonStyle(TextActionStyle())
        }
        if free {
            FitRow(spacing: Space.cards) {
                Button("Añadir ejercicio") { picking = true }.buttonStyle(SecondaryStyle())
                if mode == "session" {
                    Button("Descartar el entreno") { confirmDiscard = true }.buttonStyle(TextActionStyle())
                }
            }
        }
    }

    /// La barra de acción (§1.2): fija abajo, fuera del desplazamiento. En la serie, el descanso en marcha encima de
    /// «Serie hecha»; en el descanso, −15 s, +15 s y «Saltar», todos de `Target.large`. El aviso queda por encima
    /// (`model.bottomBar`, Notice.swift).
    @ViewBuilder
    private func bar(_ e: StrengthExercise?, now: Logging, rest: RestState?, left: Int, inSet: Bool, inRest: Bool) -> some View {
        let resting = rest != nil && left > 0
        if inSet || inRest || resting {
            VStack(spacing: Space.row) {
                if let rest, resting, !inRest { RestBar(end: rest.endsAt, total: Int(rest.seconds)) }
                if inRest {
                    FitRow(spacing: Space.row) {
                        // fixedSize: en el Pro Max la fila los apretaba y «Saltar» se partía en «Salta / r»; si no caben
                        // enteros, FitRow los pone en columna (lámina descanso, CI 48318429318)
                        Button { model.run { model.core.adjustRest(seconds: -15) } } label: {
                            Text("−15 s").frame(minHeight: Target.large)
                        }.buttonStyle(SecondaryStyle()).fixedSize()
                        Button { model.run { model.core.adjustRest(seconds: 15) } } label: {
                            Text("+15 s").frame(minHeight: Target.large)
                        }.buttonStyle(SecondaryStyle()).fixedSize()
                        Button { model.run { model.core.skipRest() } } label: {
                            Text("Saltar").frame(minHeight: Target.large)
                        }.buttonStyle(PrimaryStyle()).fixedSize()
                    }.frame(maxWidth: .infinity)
                } else if inSet, let e {
                    let today = e.done.contains { Int($0.set) == setNo }
                    Button { save(e, weight: weightOf(now.typed), reps: now.reps, kind: now.kind) } label: {
                        Text(today ? "Guardar cambio" : "Serie hecha").frame(maxWidth: .infinity, minHeight: Target.large)
                    }.buttonStyle(PrimaryStyle())
                }
            }
            .padding(.horizontal, Space.screenX).padding(.vertical, Space.row)  // sin fondo: flota, como la barra de pestañas
            // Lo que mide la barra: el aviso se pone por encima y nunca la tapa (R10w, conflicto 5)
            .onGeometryChange(for: CGFloat.self) { $0.size.height } action: { model.bottomBar = $0 }
            .onDisappear { model.bottomBar = 0 }
        }
    }

    /// Los valores de partida de la serie: al corregir, los de esa serie; si no, el peso de la última serie de trabajo de
    /// hoy, el propuesto o el de la última vez, y las repeticiones de la última vez con ese mismo peso (progresión doble).
    /// Son función de la serie, no estado: al pasar a la siguiente se ven desde el primer pintado, sin parpadeo.
    private func startOf(_ e: StrengthExercise?, _ set: Int) -> Logging {
        let key = "\(e?.name ?? "")-\(set)-\(e?.done.count ?? 0)"
        guard let e else { return Logging(key: key, typed: "", reps: 1, kind: nil) }
        let today = e.done.first { Int($0.set) == set }
        let previous = e.previous.first { Int($0.set) == set }
        let lastToday = e.done.last { $0.kind != "warmup" && $0.kind != "drop" }
        let weight = today != nil
            ? today?.weightKg?.doubleValue
            : lastToday?.weightKg?.doubleValue ?? e.weightKg?.doubleValue ?? previous?.weightKg?.doubleValue
        let samePrevious = previous.flatMap { $0.weightKg?.doubleValue == e.weightKg?.doubleValue ? Int($0.reps) : nil }
        return Logging(key: key, typed: weight.map { kgText($0) } ?? "",
                       reps: today.map { Int($0.reps) } ?? samePrevious ?? Int(e.repsLow), kind: today?.kind)
    }

    /// Lo apuntado ahora: lo tecleado si es de esta serie y, si no, los valores de partida.
    private func entered(_ base: Logging) -> Logging {
        if let l = logging, l.key == base.key { return l }
        return base
    }

    /// Un campo de la serie. El getter lee el último valor en cada paso, así que mantener pulsado − o + suma sobre él y
    /// no sobre el del pintado en que empezó.
    private func field<T>(_ base: Logging, _ path: WritableKeyPath<Logging, T>) -> Binding<T> {
        Binding(get: { entered(base)[keyPath: path] },
                set: { v in var next = entered(base); next[keyPath: path] = v; logging = next })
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
    // Lo que se apunta vive en StrengthSessionView: «Serie hecha» está en su barra de acción (R3b C2)
    @Binding var typed: String
    @Binding var reps: Int
    @Binding var kind: String?
    @State private var sheet: String?  // "card" o "swap"

    /// Un paso de peso: ± 2,5 kg sobre lo escrito (vacío, desde 0); al bajar de 0 se queda sin peso.
    private func stepWeight(_ d: Double) {
        let v = (weightOf(typed) ?? 0) + d
        typed = v > 0 ? kgText(v) : ""
    }

    private func stepReps(_ d: Int) { reps = min(600, max(1, reps + d * (e.timed ? 5 : 1))) }

    var body: some View {
        let today = e.done.first { Int($0.set) == setNo }
        let previous = e.previous.first { Int($0.set) == setNo }
        let unit = e.timed ? "segundos" : "repeticiones"
        HStack(spacing: Space.text) {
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
        HStack(alignment: .top, spacing: Space.group) {
            ExerciseFigure(pattern: e.pattern).frame(width: 64, height: 64)
                .background(Palette.band).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
            VStack(alignment: .leading, spacing: Space.hair) {
                // fixedSize: con letra grande, el nombre se reparte en varias líneas en lugar de recortarse
                Text(e.name).font(.cardTitle).fixedSize(horizontal: false, vertical: true)
                Secondary("Serie \(setNo) de \(max(Int(e.sets), setNo)) · \(e.repsLow)–\(e.repsHigh) \(unit)")
                if let rir = e.rir { Text(effort(Int(rir.int32Value))).font(.ui(.secondary, .bold)) }
                if let original = e.original { Secondary("En lugar de \(original)") }
                if let superset = e.superset { Secondary("Superserie \(superset): alterna sus ejercicios y descansa al acabar la ronda") }
            }
        }
        FitRow(spacing: Space.cards) {
            // El historial va delante en la ficha: el enlace lo dice si ya lo has hecho (R3b C6)
            Button(e.previous.isEmpty && e.done.isEmpty ? "Cómo se hace" : "Cómo se hace · Tu historial") { sheet = "card" }
                .buttonStyle(TextActionStyle())
            if swap != nil { Button("Cambiar ejercicio") { sheet = "swap" }.buttonStyle(TextActionStyle()) }
        }
        .sheet(isPresented: Binding(get: { sheet != nil }, set: { if !$0 { sheet = nil } })) {
            ExerciseSheet(name: e.name, original: e.original, onSwap: sheet == "swap" ? swap : nil)
        }
        if let s = e.suggestion {
            Text(s).font(.small).frame(maxWidth: .infinity, alignment: .leading).padding(Space.group)
                .background(Palette.okSoft).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
        }
        // Una cifra por fila, de 64 sin encoger: se lee a un metro (decisión 1 de Gabriel; revisa la del 2026-11-18)
        FarRow(unit: "kg", less: ("Menos peso", { stepWeight(-2.5) }), more: ("Más peso", { stepWeight(2.5) })) {
            // El peso se escribe aquí mismo, sin diálogo (R3b C2 B); «Listo» del teclado lo cierra sin apuntar la serie
            TextField("—", text: $typed)
                .font(.num(.far, .semibold, relativeTo: .largeTitle)).dynamicTypeSize(...DynamicTypeSize.accessibility2)
                .keyboardType(.decimalPad).multilineTextAlignment(.center)
                .accessibilityLabel(weightOf(typed) == nil ? "Sin peso" : "Peso en kg")
        }
        FarRow(unit: unit, less: ("Menos \(unit)", { stepReps(-1) }), more: ("Más \(unit)", { stepReps(1) })) {
            // Control ajustable: con VoiceOver, arriba y abajo son un paso (§5)
            Text(amount(reps, timed: e.timed))
                .font(.num(.far, .semibold, relativeTo: .largeTitle)).dynamicTypeSize(...DynamicTypeSize.accessibility2)
                .fixedSize()
                .accessibilityLabel(unit).accessibilityValue("\(reps) \(unit)")
                .accessibilityAdjustableAction { stepReps($0 == .increment ? 1 : -1) }
        }
        if e.barbell, let w = weightOf(typed), let plates = model.core.plates(weightKg: w) { Secondary(plates) }
        if today == nil, let previous { Secondary("La última vez: \(setText(previous, timed: e.timed))") }
        // Tipo de serie: las de calentamiento y las descendentes se suman a las del plan y no cuentan para subir el peso.
        // Se usa poco: en una fila que se abre, no entre las cifras y «Serie hecha» (R4 P-03 B, R3b C2)
        Fold(title: "Tipo de serie", line: DataKt.SET_KINDS[kind ?? ""] ?? "Normal", startOpen: kind != nil) {
            ChipChoice(title: "Tipo de serie", options: [(String?.none, "Normal")] + DataKt.SET_KIND_KEYS.map { (String?.some($0), DataKt.SET_KINDS[$0] ?? $0) }, selection: $kind)
        }
        if today != nil { Button("Borrar la serie", action: remove).buttonStyle(TextActionStyle()) }
        if let next {
            (Text("Después: ").foregroundColor(Palette.muted) + Text(next.name).bold()).font(.small).padding(.top, Space.text)
        }
    }
}

/// La fila de una cifra a un metro (§1.1): la cifra de `Num.far` 64, que **nunca encoge**, su unidad debajo, y − y + de
/// `Target.large` a los lados; si no caben, debajo de la cifra, mitad y mitad. La fila reserva siempre el sitio de
/// «102,5» (5 caracteres), no el del valor escrito: así las dos filas van iguales y no cambian de forma al teclear.
private struct FarRow<Value: View>: View {
    let unit: String
    let less: (String, () -> Void)
    let more: (String, () -> Void)
    @ViewBuilder var value: Value

    var body: some View {
        let number = VStack(spacing: Space.tight) {
            ZStack {
                Text("102,5").font(.num(.far, .semibold, relativeTo: .largeTitle))
                    .dynamicTypeSize(...DynamicTypeSize.accessibility2).hidden()
                value
            }
            Text(unit).font(.ui(.label, relativeTo: .caption)).foregroundStyle(Palette.muted)
        }
        ViewThatFits(in: .horizontal) {
            // Con separadores, y no con un ancho flexible, el ancho que mide `ViewThatFits` es el de verdad: 56 + 8 + la
            // cifra de 5 caracteres + 8 + 56 (a 64, 340; cabe desde 390 de pantalla, §1.1)
            HStack(spacing: 0) {
                FarStep(icon: "minus", step: less)
                Spacer(minLength: Space.row)
                number
                Spacer(minLength: Space.row)
                FarStep(icon: "plus", step: more)
            }
            VStack(spacing: Space.row) {
                number
                HStack(spacing: Space.row) {
                    FarStep(icon: "minus", step: less).frame(maxWidth: .infinity)
                    FarStep(icon: "plus", step: more).frame(maxWidth: .infinity)
                }
            }
        }
        .frame(maxWidth: .infinity)
        .padding(Space.inCard)
        .background(Palette.surface)
        .clipShape(RoundedRectangle(cornerRadius: Radius.card, style: .continuous))
    }
}

private struct FarStep: View {
    let icon: String
    let step: (String, () -> Void)
    var body: some View {
        Button(action: step.1) {
            Glyph(name: icon, size: 28)
                .frame(minWidth: Target.large, minHeight: Target.large).glass(Palette.chip, in: Capsule(), enabled: false)
        }
        .buttonStyle(RowStyle())
        // Mantener pulsado repite, como el Stepper del sistema: 40 kg desde vacío es un gesto, no 16 toques (R4 P-03)
        .buttonRepeatBehavior(.enabled)
        .accessibilityLabel(step.0)
    }
}

private struct RestView: View {
    let end: Int64
    let total: Int
    let e: StrengthExercise?
    let setNo: Int
    let logged: (StrengthExercise, LoggedSet)?
    let remove: (StrengthExercise, Int) -> Void
    let rate: (Int) -> Void

    var body: some View {
        // El anillo crece con el reloj: diámetro = máx(220, 4 × la cifra); a `Num.far` 64, 256 (§2)
        let ring = max(220, 4 * NumSize.far.rawValue)
        // Solo el reloj se repinta cada cuarto de segundo, no la sesión entera (R10i)
        TimelineView(.periodic(from: .now, by: 0.25)) { t in
            let left = secondsLeft(end, t.date)
            ZStack {
                Circle().stroke(Palette.chip, lineWidth: 14)
                Circle().trim(from: 0, to: CGFloat(left) / CGFloat(max(total, 1)))
                    .stroke(Palette.ok, style: StrokeStyle(lineWidth: 14, lineCap: .round)).rotationEffect(.degrees(-90))
                VStack(spacing: Space.hair) {
                    // El reloj tampoco encoge (decisión 1 de Gabriel, que revisa la del 2026-11-18): crece el anillo
                    Text(clock(left)).font(.num(.far, .semibold, relativeTo: .largeTitle))
                        .dynamicTypeSize(...DynamicTypeSize.accessibility2).fixedSize()
                    Secondary("descanso de \(clock(total))").lineLimit(1).minimumScaleFactor(0.5)
                }
                .padding(.horizontal, Space.section)
            }
            .frame(width: ring, height: ring).frame(maxWidth: .infinity).padding(.top, Space.row)
            .accessibilityElement(children: .combine)
        }
        if case let (ex, s)? = logged {
            Module(background: Palette.okSoft) {
                Secondary("\(ex.name) · serie \(s.set) apuntada")
                Text(setText(s, timed: ex.timed)).font(.ui(.headline, .bold, relativeTo: .headline))
                // El camino fijo de «Deshacer», sin límite de tiempo (R4 P-02)
                Button("Borrar la serie") { remove(ex, Int(s.set)) }.buttonStyle(TextActionStyle())
                // Opcional: con lo que te quedaba, Brivel no sube el peso si fuiste más cerca del fallo de lo indicado
                if ex.rir != nil {
                    Secondary("¿Cuántas más podías hacer?")
                    HStack(spacing: Space.row) {
                        ForEach(0...4, id: \.self) { n in
                            let on = s.rir?.intValue == n
                            Button { rate(n) } label: {
                                Text(n == 4 ? "4+" : "\(n)").font(.mono(.headline, .semibold)).frame(maxWidth: .infinity, minHeight: 44)
                                    .foregroundStyle(on ? Palette.onOk : Palette.text)
                                    .glass(on ? Palette.ok : Palette.surface, tint: on ? Palette.ok : nil, in: Capsule())
                            }
                            .buttonStyle(RowStyle()).accessibilityLabel("Me quedaban \(n == 4 ? "4 o más" : "\(n)")")
                            .accessibilityAddTraits(on ? .isSelected : [])
                        }
                    }
                }
            }
        }
        if let e {
            Module {
                Secondary("Ahora")
                Text("\(e.name) · serie \(setNo)").font(.ui(.headline, .bold, relativeTo: .headline))
                if let s = e.done.first(where: { Int($0.set) == setNo }) ?? e.previous.first(where: { Int($0.set) == setNo }) {
                    Secondary("La última vez: \(setText(s, timed: e.timed))")
                }
            }
        }
    }
}

/// El descanso en marcha, dentro de la barra de acción (encima de «Serie hecha») o abajo en la vista «Sesión».
private struct RestBar: View {
    let end: Int64
    let total: Int
    var body: some View {
        TimelineView(.periodic(from: .now, by: 0.25)) { t in
            let left = secondsLeft(end, t.date)
            HStack(spacing: Space.group) {
                Text("Descanso").font(.ui(.body, .bold)).foregroundStyle(Palette.bg)
                GeometryReader { g in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Palette.muted)
                        Capsule().fill(Palette.ok).frame(width: g.size.width * CGFloat(left) / CGFloat(max(total, 1)))
                    }
                }.frame(height: 6)
                Text(clock(left)).font(.num(.s, .semibold)).foregroundStyle(Palette.bg)
            }
            .padding(.horizontal, Space.screenX).padding(.vertical, Space.group)
            .background(Palette.text).clipShape(Capsule())
        }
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
                Text(e.name).font(.section)
                Spacer()
                Text("\(e.done.count)/\(e.sets)").font(.mono(.label)).foregroundStyle(Palette.muted)
            }
            if let superset = e.superset { Source(text: "Superserie \(superset)") }
            Grid(horizontalSpacing: Space.text, verticalSpacing: Space.row) {
                GridRow {
                    ForEach(["SERIE", "ANTERIOR", e.timed ? "PESO" : "kg", e.timed ? "s" : "REPS", ""], id: \.self) {
                        Text($0).font(.ui(.caption, .semibold, relativeTo: .caption2)).foregroundStyle(Palette.muted).lineLimit(1).minimumScaleFactor(0.6).gridColumnAlignment(.leading)
                    }
                }
                ForEach(1...max(Int(e.sets), e.done.count), id: \.self) { n in
                    let today = e.done.first { Int($0.set) == n }
                    let before = e.previous.first { Int($0.set) == n }
                    let now = isCurrent && n == currentSet && today == nil
                    GridRow {
                        // La letra del tipo de serie (C, D o F) junto al número; VoiceOver lee el nombre entero
                        Text(setMark(n, today?.kind)).font(.mono(.body)).accessibilityLabel(setSpoken(n, today?.kind))
                        Text(before.map { setText($0, timed: e.timed) } ?? "—").font(.mono(.label)).foregroundStyle(Palette.muted).lineLimit(1).minimumScaleFactor(0.6)
                        Cell(text: today.map { kgText($0.weightKg?.doubleValue) } ?? "—", done: today != nil, now: now)
                        Cell(text: today.map { amount(Int($0.reps), timed: e.timed) } ?? "—", done: today != nil, now: now)
                        Glyph(name: "check", size: 16, color: today != nil ? Palette.onOk : Palette.muted)
                            .frame(width: 30, height: 30).background(today != nil ? Palette.ok : Palette.chip)
                            .clipShape(RoundedRectangle(cornerRadius: Radius.cell, style: .continuous))
                    }
                    .contentShape(Rectangle())
                    .onTapGesture { open(n) }
                    .accessibilityElement(children: .combine)
                    .accessibilityAddTraits(.isButton)
                    .accessibilityHint("Abrir la serie \(n)")
                }
            }
            if controls == nil, let more {
                Button("Otra serie", action: more).buttonStyle(TextActionStyle())
            }
            if let c = controls {
                FitRow(spacing: Space.cards) {
                    Button("Otra serie", action: c.addSet).buttonStyle(TextActionStyle())
                    if c.canRemoveSet { Button("Una serie menos", action: c.removeSet).buttonStyle(TextActionStyle()) }
                    Button("Quitar", action: c.remove).buttonStyle(TextActionStyle()).accessibilityLabel("Quitar \(e.name)")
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
        Text(text).font(.mono(text.count > 5 ? .caption : .label)).foregroundStyle(done ? Palette.text : Palette.muted).lineLimit(1).minimumScaleFactor(0.6)
            .frame(maxWidth: .infinity).padding(.vertical, Space.text)
            .background(done ? Palette.okSoft : now ? Palette.surface : Palette.chip)
            .clipShape(RoundedRectangle(cornerRadius: Radius.cell, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Radius.cell, style: .continuous).stroke(now ? Palette.ok : .clear, lineWidth: 2))
    }
}

private struct Finished: View {
    let other: [String]
    let close: () -> Void
    var body: some View {
        Module(background: Palette.okSoft) {
            HStack(spacing: Space.row) { Glyph(name: "check", size: 22, color: Palette.ok); Text("Sesión completa").font(.section) }
            Secondary("Queda apuntada: la próxima vez Brivel te propone el peso con estas series.")
            ForEach(other, id: \.self) { Secondary($0) }
            Button(action: close) { Text("Terminar").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
        }
    }
}
