import SwiftUI
import Shared

struct TodayView: View {
    @EnvironmentObject var model: AppModel
    @ObservedObject private var watch = WatchPairing.shared  // con un Apple Watch emparejado no se invita a conectar (R3a P7)
    @Environment(\.dynamicTypeSize) private var typeSize
    let openGoal: () -> Void
    @Binding var detail: String?  // la sesión abierta con «Detalles»; la guarda RootView para restaurarla
    @Binding var editing: Bool  // «Editar Hoy»; la guarda RootView para las capturas del CI
    @AccessibilityFocusState private var widgetFocus: String?  // «Cerrar» quita la invitación: el foco, a «Añadir a Hoy» (T2)

    var body: some View {
        let _ = model.version
        let screen = model.core.todayScreen()
        let day = screen.day
        // Con letra de accesibilidad, el check-in sale de la tarjeta y va bajo la sesión: si no, la bajaba de la pantalla (R1)
        let big = typeSize.isAccessibilitySize
        if let opened = day.items.first(where: { $0.slot == detail }) {
            // La sesión entera en su pantalla; el botón de volver deja Hoy como estaba
            ScrollView {
                VStack(alignment: .leading, spacing: Space.cards) {
                    ScreenTitle(text: opened.title, leading: { BackButton(label: "Volver a Hoy") { detail = nil } }, trailing: { EmptyView() })
                    DayContent(day: day, today: true, only: opened.slot)
                }.padding(.horizontal, Space.screenX).padding(.vertical, Space.screenY)
            }.background(Palette.bg)
            .accessibilityAction(.escape) { detail = nil }  // el gesto de escape de VoiceOver vuelve, como «‹» (UX-R10i-017)
        } else {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.cards) {
                ScreenTitle(text: "Hoy", subtitle: screen.dateLabel, leading: { EmptyView() }, trailing: {
                    Button(editing ? WidgetsKt.EDIT_TODAY_DONE : WidgetsKt.EDIT_TODAY_ENTER) { setEditing(!editing) }
                        .buttonStyle(TextActionStyle()).frame(minHeight: 44).accessibilityFocused($widgetFocus, equals: "editar")
                })
                // El objetivo vive en un solo sitio, Perfil › Objetivo (decisión 7 de Gabriel, 2026-12-09): esta línea lleva allí
                if let goal = screen.goalLine {
                    Button { model.open("/perfil/objetivo") } label: {
                        HStack(spacing: Space.tight) { Secondary(goal).multilineTextAlignment(.leading); RowChevron() }
                            .frame(minHeight: 44)
                    }.buttonStyle(RowStyle())
                }
                if screen.noPlan { Button("Quiero un plan de Brivel", action: openGoal).buttonStyle(TextActionStyle()) }
                if screen.goalFinished {
                    Module {
                        Text("Tu carrera ya pasó").font(.section)
                        Secondary("¿Qué quieres ahora? Otra carrera, mantener la forma o descansar unos días.")
                        Button("Elegir objetivo", action: openGoal).buttonStyle(PrimaryStyle())
                    }
                }
                // «Tu cuerpo hoy» (R3a P1, opción B): cómo estás o por qué toca la sesión, sin repetirla, y, si falta el
                // dato de hoy, las tres preguntas aquí mismo (antes, el widget «¿Cómo estás hoy?»)
                if !screen.stateTitle.isEmpty {
                    StateCard(tone: screen.tone, title: screen.stateTitle, detail: screen.stateDetail, source: screen.garminNote, why: screen.why) {
                        if !big { CheckIn(screen: screen) }
                    }
                    .accessibilityElement(children: .contain).accessibilityLabel("Tu cuerpo hoy")
                }
                Figures(figures: screen.figures, stacked: big)
                if let run = screen.rateRun { RateRunCard(run: run) }
                if screen.noPlan && day.items.isEmpty { NoRoutineToday(next: screen.nextRoutine) }
                if day.items.isEmpty {
                    DayContent(day: day, today: true)
                } else {
                    ForEach(Array(day.items.enumerated()), id: \.offset) { _, item in
                        CompactSession(day: day, item: item, brief: screen.briefs[item.slot]) { detail = item.slot }
                    }
                }
                // Lo hecho hoy que no cuenta por ninguna sesión: la misma tarjeta que la planificada, con su detalle
                ForEach(Array(screen.outside.enumerated()), id: \.offset) { _, a in DoneCard(activity: a, compact: true) }
                if big && !screen.stateTitle.isEmpty { CheckIn(screen: screen, compact: true) }
                // La única invitación a conectar de Hoy, debajo de la sesión para no moverla; cerrada, no vuelve y queda la
                // línea del detalle (decisión 7). Con un Apple Watch emparejado ya hay adónde enviar la sesión
                if model.core.connectInvite && !watch.paired {
                    Callout(title: TextsKt.CONNECT_TITLE, text: TextsKt.CONNECT_TEXT, action: TextsKt.CONNECT_ACTION,
                            onAction: { model.open(model.core.connectRoute) },
                            onClose: { model.run(focus: { widgetFocus = "" }) { model.core.closeConnectInvite() } })
                }
                // Widgets (TodayWidgets.swift): la semana de serie y los que se añadan
                TodayWidgets(screen: screen, editing: $editing, focus: $widgetFocus)
            }.padding(.horizontal, Space.screenX).padding(.vertical, Space.screenY)
        }.background(Palette.bg)
        .accessibilityAction(.escape) { if editing { setEditing(false) } }  // el gesto de volver sale del modo, no de la pestaña
        }
    }

    /// Entra o sale de «Editar Hoy»; VoiceOver lo dice, y al salir el foco vuelve a «Editar».
    private func setEditing(_ on: Bool) {
        editing = on
        model.announce(on ? WidgetsKt.EDIT_TODAY_OPENED : WidgetsKt.EDIT_TODAY_CLOSED)
        if !on { DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) { widgetFocus = "editar" } }
    }
}

/// La semana en tres cifras (Gabriel, 2026-12-29): cardio, fuerza y qué toca mañana; las escribe el núcleo.
private struct Figures: View {
    let figures: [TodayFigure]
    let stacked: Bool  // con letra de accesibilidad, una debajo de otra

    var body: some View {
        if figures.isEmpty {
            EmptyView()
        } else if stacked {
            // Cada una en su línea y en una sola tarjeta: si no, empujaban la sesión fuera de la pantalla
            VStack(alignment: .leading, spacing: Space.tight) {
                ForEach(figures, id: \.label) { f in
                    TitleRow {
                        Text(f.label).font(.small).foregroundStyle(Palette.muted)
                    } trailing: {
                        Text(f.note.hasPrefix("de ") ? "\(f.value) \(f.note)" : f.value).font(.ui(.body, .bold))
                    }
                    .accessibilityElement(children: .ignore).accessibilityLabel(f.spoken)
                }
            }
            .padding(Space.group).frame(maxWidth: .infinity, alignment: .leading)
            .background(Palette.surface).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
        } else {
            HStack(alignment: .top, spacing: Space.row) {
                ForEach(figures, id: \.label) { f in
                    VStack(alignment: .leading, spacing: Space.hair) {
                        Text(f.label).font(.caption12).foregroundStyle(Palette.muted)
                        Text(f.value).font(.ui(.headline, .bold, relativeTo: .headline)).fixedSize(horizontal: false, vertical: true)
                        Text(f.note).font(.caption12).foregroundStyle(Palette.muted)
                    }
                    .padding(Space.inCard)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                    .background(Palette.surface).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
                    .accessibilityElement(children: .ignore).accessibilityLabel(f.spoken)
                }
            }.fixedSize(horizontal: false, vertical: true)  // las tres, tan altas como la más alta
        }
    }
}

/// El check-in de «Tu cuerpo hoy» (R3a P1, opción B), como CheckIn en Today.tsx: sin datos de cómo has dormido, para qué
/// sirven las tres preguntas y «Responder 3 preguntas»; respondidas, lo respondido y «Cambiar mis respuestas», que parte
/// de ellas (UX-R03A-012). El texto de cada caso es `readinessNote` del núcleo: nunca «ajustado» si nada lo ajustó
/// (UX-R01-002). `compact`: con letra de accesibilidad, bajo la sesión y en una línea (crítica de R1).
private struct CheckIn: View {
    @EnvironmentObject var model: AppModel
    let screen: TodayScreen
    var compact = false
    @State private var open = false
    @State private var sleep = 3
    @State private var energy = 3
    @State private var soreness = 3
    private let ratings = (1...5).map { n in ("\(n)", n == 1 ? "1 mal" : n == 5 ? "5 bien" : "\(n)") }

    /// Abre las preguntas con lo respondido hoy o, si no, en 3.
    private func start() {
        let answered = screen.readinessAnswers
        sleep = Int(answered?.sleep ?? 3)
        energy = Int(answered?.energy ?? 3)
        soreness = Int(answered?.soreness ?? 3)
        open = true
    }

    var body: some View {
        // En la tarjeta teñida, las acciones de texto van en el color del texto: el verde daba 4,29–4,38:1 (crítica de R9)
        let color = compact ? Palette.ok : Palette.text
        if open {
            ForEach([("Sueño", $sleep), ("Energía", $energy), ("Agujetas o molestias", $soreness)], id: \.0) { label, value in
                VStack(alignment: .leading, spacing: Space.text) {
                    Text(label).font(.small)
                    Segmented(options: ratings, selected: "\(value.wrappedValue)") { value.wrappedValue = Int($0) ?? 3 }
                }
                .accessibilityElement(children: .contain).accessibilityLabel(label)  // un grupo por pregunta, con su nombre
            }
            FitRow(spacing: Space.cards) {
                Button("Ajustar hoy") {
                    let (s, e, a) = (sleep, energy, soreness)
                    open = false
                    model.run { try model.core.answerReadiness(sleep: Int32(s), energy: Int32(e), soreness: Int32(a)) }
                }.buttonStyle(PrimaryStyle())
                Button("Cancelar") { open = false }.buttonStyle(SecondaryStyle(fill: Palette.surface))
            }
        } else if compact && screen.askReadiness {
            Button(ScreensKt.READINESS_ACTION) { start() }
                .buttonStyle(TextActionStyle(color: color)).frame(minHeight: 44)
                .onAppear { if UserDefaults.standard.bool(forKey: "checkin") { start() } }  // `-checkin YES`: capturas del CI
        } else {
            if !screen.readinessNote.isEmpty { Text(screen.readinessNote).font(.small) }
            if screen.askReadiness {
                Button { start() } label: { Text(ScreensKt.READINESS_ACTION).frame(maxWidth: .infinity) }
                    .buttonStyle(SecondaryStyle(fill: Palette.surface))
                    .onAppear { if UserDefaults.standard.bool(forKey: "checkin") { start() } }  // `-checkin YES`: capturas del CI
            } else if screen.readinessAnswers != nil {
                Button("Cambiar mis respuestas") { start() }.buttonStyle(TextActionStyle(color: color)).frame(minHeight: 44)
            }
        }
    }
}

/// La sesión de hoy, compacta: lo de cada día aquí y el resto en «Detalles» (como en Android y la web).
private struct CompactSession: View {
    @EnvironmentObject var model: AppModel
    let day: DayView
    let item: PlanItem
    let brief: String?  // los ejercicios en una línea, del núcleo
    let open: () -> Void
    @AccessibilityFocusState private var toDetails: Bool  // «La he hecho» desaparece: el foco pasa a «Detalles» (R4 P-08)

    var body: some View {
        let done = day.doneSports.contains(item.slot) || day.doneSports.contains(item.sport)
        Module(accent: done ? Palette.ok : nil) {
            CardHead(sport: item.sport, label: sportLabel(item.sport), done: done,
                     minutes: item.doneMin?.int32Value ?? item.durationMin, check: false, title: item.title)
            Secondary(brief ?? item.doneDetail ?? item.target ?? item.hint)
            if item.chosen { Secondary("Elegida por ti") }
            if let note = item.doneNote { Secondary(note) }
            if item.isStrength {
                // «Seguir · 1 de 5 series» con la fuerza a medias, que ya no sale «Hecha» (R3b C7)
                Button { model.strengthDate = day.date } label: { Text(model.core.strengthAction(date: day.date)).frame(maxWidth: .infinity) }
                    .buttonStyle(PrimaryStyle())
            }
            TitleRow {
                FitRow(spacing: Space.cards) {
                    if !done {
                        Button("La he hecho") {
                            model.run(focus: { toDetails = true }) { try model.core.markDone(date: day.date, sport: item.sport) }
                        }.buttonStyle(TextActionStyle())
                        // A la vista, con un toque: hoy, sin hacer y con adónde enviarla (R3a P7)
                        if day.isToday && SendToWatch.available(model.core) { SendToWatch(sport: item.sport) }
                    }
                }
            } trailing: {
                Button(action: open) { HStack(spacing: Space.hair) { Text("Detalles"); Glyph(name: "chevron_right", size: 18, color: Palette.ok).accessibilityHidden(true) } }.buttonStyle(TextActionStyle()).accessibilityFocused($toDetails)
            }
        }
    }
}

/// «Enviar al reloj» con su espera a la vista (R3a P7, crítica de R10w), en la tarjeta de Hoy y en el detalle: va al último
/// destino (`watchDestination`) sin preguntar; con dos y ninguno guardado, pregunta una vez y lo guarda. Mientras envía
/// dice «Enviando…», que VoiceOver lee, y no admite otro toque. `change`: con dos destinos, «Cambiar destino» al lado.
struct SendToWatch: View {
    @EnvironmentObject var model: AppModel
    let sport: String
    var change = false
    @State private var sending = false
    @State private var choosing = false
    @State private var thenSend = true  // la elección viene de «Enviar al reloj» (y envía) o de «Cambiar destino» (solo guarda)

    /// Hay adónde enviar: Garmin Connect o intervals.icu (`watchRoute`) o un Apple Watch emparejado.
    static func available(_ core: Shared.BrivelApp) -> Bool { core.watchRoute != nil || WatchPairing.shared.paired }

    var body: some View {
        let core = model.core
        let both = core.watchRoute != nil && WatchPairing.shared.paired
        FitRow(spacing: Space.cards) {
            Button {
                guard !sending else { return }
                if both && core.watchDestination == nil { thenSend = true; choosing = true }
                else { send(toWatch: core.watchRoute == nil || (both && core.watchDestination == "applewatch")) }
            } label: {
                HStack(spacing: Space.text) {
                    Glyph(name: "watch", size: 18, color: Palette.ok).accessibilityHidden(true)  // UX-R09-001
                    Text(sending ? "Enviando…" : "Enviar al reloj")
                }
            }
            .font(.ui(.secondary, .bold)).buttonStyle(TextActionStyle()).frame(minHeight: 44)
            if change && both {
                Button("Cambiar destino") { thenSend = false; choosing = true }
                    .font(.ui(.secondary, .bold)).buttonStyle(TextActionStyle()).frame(minHeight: 44)
            }
        }
        .confirmationDialog("¿Adónde la envías?", isPresented: $choosing, titleVisibility: .visible) {
            Button("Apple Watch") { pick("applewatch") }
            Button(core.watchRoute ?? "Reloj") { pick(core.garminConnected ? "garmin" : "intervals") }
            Button("Cancelar", role: .cancel) {}
        }
    }

    private func pick(_ destination: String) {
        model.core.watchDestination = destination
        if thenSend { send(toWatch: destination == "applewatch") }
    }

    private func send(toWatch: Bool) {
        sending = true
        if toWatch {
            model.runAsync("Enviada al Apple Watch: la tienes en la app Entreno del reloj") {
                defer { sending = false }
                _ = try await AppleWatchSender.send(try model.core.watchWorkouts(sport: sport))
            }
        } else {
            model.runAsync(model.core.watchSentText) {
                defer { sending = false }
                _ = try await model.core.sendToday(sport: sport)
            }
        }
    }
}

/// Las sesiones de un día con sus acciones: hecha, cambiar de deporte, enviar al reloj, moverla, hoy no puedo.
struct DayContent: View {
    @EnvironmentObject var model: AppModel
    let day: DayView
    let today: Bool
    var only: String? = nil  // una sola sesión: la pantalla de «Detalles»

    var body: some View {
        let core = model.core
        VStack(alignment: .leading, spacing: Space.cards) {
            // En Hoy la tarjeta de estado ya dice que descansas: aquí solo lo que se puede hacer
            let changeable = core.canChangeDay(date: day.date)
            if day.items.isEmpty && (!today || changeable) {
                Module {
                    if !today { Text("Descanso").font(.section) }
                    if !today, let note = day.note { Secondary(note) }
                    if changeable {
                        Button(today ? "Prefiero entrenar hoy" : "Prefiero entrenar este día") {
                            model.run { try core.changeDay(date: day.date, minutes: core.minutesToTrain(day: day)) }
                        }.buttonStyle(SecondaryStyle())
                    }
                }
            }
            ForEach(Array(day.items.filter { only == nil || $0.slot == only }.enumerated()), id: \.offset) { _, item in
                SessionItem(day: day, item: item, today: today)
            }
            ForEach(Array(day.matches.enumerated()), id: \.offset) { _, m in
                ReasonRow(reason: Reason(text: m.text, evidence: nil), color: m.counts ? Palette.ok : Palette.caution)
            }
            // En Hoy, sin ajuste, los motivos ya van en la tarjeta de estado
            if !today || !day.adjustments.isEmpty {
                ForEach(Array(day.reasons.enumerated()), id: \.offset) { _, r in ReasonRow(reason: r, color: Palette.ok) }
            }
            if changeable && !day.items.isEmpty {
                Button(today ? "Hoy no puedo entrenar" : "Este día no puedo entrenar") { model.run { try core.changeDay(date: day.date, minutes: 0) } }.buttonStyle(TextActionStyle(color: Palette.muted))
                    .font(.ui(.secondary, .semibold)).foregroundStyle(Palette.muted)
            }
        }
    }
}

private struct SessionItem: View {
    @EnvironmentObject var model: AppModel
    let day: DayView
    let item: PlanItem
    let today: Bool
    @State private var open = false
    @State private var moving = false  // la hoja «Mover» abierta
    @State private var moveTo: String?  // el día elegido en la hoja: se mueve al cerrarse, como pide la especificación
    // «La he hecho» y «No la hice» se sustituyen en el mismo sitio: el foco pasa al que queda, también tras «Deshacer»
    @AccessibilityFocusState private var toMark: Bool
    @AccessibilityFocusState private var toMove: Bool  // al cerrar la hoja, el foco vuelve a «Moverla a otro día»
    private static var autoMoved = false  // `-move auto`: la hoja se abre una vez, en la primera sesión

    var body: some View {
        let core = model.core
        let done = day.doneSports.contains(item.slot) || day.doneSports.contains(item.sport)
        SessionCard(item: item, done: done) {
            FitRow(spacing: Space.inCard) {
                if item.isStrength && (day.isPast || today) {
                    // Apuntar las series ya la cuenta como hecha
                    Button { model.strengthDate = day.date } label: {
                        Text(core.strengthAction(date: day.date)).frame(maxWidth: .infinity)
                    }.buttonStyle(PrimaryStyle())
                    if !done {
                        Button("La he hecho") { model.run(focus: { toMark = true }) { try core.markDone(date: day.date, sport: item.sport) } }
                            .buttonStyle(SecondaryStyle()).accessibilityFocused($toMark)
                    }
                } else if !done && (day.isPast || today) {
                    Button { model.run(focus: { toMark = true }) { try core.markDone(date: day.date, sport: item.sport) } } label: {
                        Text("La he hecho").frame(maxWidth: .infinity)
                    }.buttonStyle(PrimaryStyle()).accessibilityFocused($toMark)
                }
                // El camino sin prisa para quitar «La he hecho», además del «Deshacer» del aviso (R4 P-02)
                if done && core.isMarkedDone(date: day.date, sport: item.sport) {
                    Button("No la hice") { model.run(focus: { toMark = true }) { core.unmarkDone(date: day.date, sport: item.sport) } }
                        .font(.ui(.secondary, .bold)).buttonStyle(TextActionStyle()).frame(minHeight: 44).accessibilityFocused($toMark)
                }
                if !done && !day.isPast && !item.alternatives.isEmpty {
                    Button(open ? "Cerrar" : "Cambiar") { open.toggle() }.buttonStyle(SecondaryStyle())
                }
            }
            if open {
                ForEach(Array(item.alternatives.enumerated()), id: \.offset) { _, alt in
                    HStack(spacing: Space.inCard) {
                        SportBadge(sport: alt.sport, size: 32)
                        Text("\(alt.title) · \(alt.durationMin) min").font(.small)
                        Spacer()
                        Button("Haré esta") {
                            model.run { try core.chooseAlternative(date: day.date, plannedSport: item.slot, chosenSport: alt.sport) }
                        }.font(.ui(.secondary, .bold)).buttonStyle(TextActionStyle())
                    }
                }
            }
            // Con adónde enviarla, «Enviar al reloj» (y «Cambiar destino» con dos); sin ninguno y con «¿Tienes reloj?» ya
            // cerrada, la línea a la conexión: nunca dos invitaciones en la misma pantalla (decisión 7)
            if today && !done {
                if SendToWatch.available(core) {
                    SendToWatch(sport: item.sport, change: true)
                } else if !core.connectInvite {
                    Button(TextsKt.CONNECT_LINE) { model.open(core.connectRoute) }
                        .font(.ui(.secondary, .bold)).buttonStyle(TextActionStyle()).frame(minHeight: 44)
                }
            }
            if let kind = item.testKind, today || day.isPast { TestResultButton(date: day.date, kind: kind) }
            if item.chosen { Button("Volver a la planificada") { model.run { core.clearChoice(date: day.date) } }.font(.ui(.secondary, .bold)).buttonStyle(TextActionStyle()) }
            if let from = item.movedFrom { Secondary("La has movido aquí desde el \(ScreensKt.dateLabel(date: from).lowercased()).") }
            // La hoja dice también por qué no se puede elegir un día (UX-R01-008): sale aunque no quede ninguno
            if !done && !day.isPast {
                Button("Moverla a otro día") { moving = true }.font(.ui(.secondary, .bold)).buttonStyle(TextActionStyle())
                    .frame(minHeight: 44).accessibilityFocused($toMove)
            }
        }
        .sheet(isPresented: $moving, onDismiss: {
            // Primero se cierra la hoja y después se mueve: el aviso, con «Deshacer», sale ya sin la hoja (T2)
            guard let to = moveTo else { return }
            moveTo = nil
            model.run(focus: { toMove = true }) { try core.moveSession(date: day.date, slot: item.slot, to: to) }
        }) {
            MoveSheetView(date: day.date, slot: item.slot) { moveTo = $0 }
        }
        .onAppear {
            // `-move auto` al lanzar: la hoja abierta para las capturas del CI (RootView elige el día)
            if UserDefaults.standard.string(forKey: "move") == "auto" && !Self.autoMoved && !done && !day.isPast {
                Self.autoMoved = true
                moving = true
            }
        }
    }
}

/// La hoja «Mover» (R3a P4; decisión 10 del director), como MoveDialog en Today.tsx: todos los días que quedan de la
/// semana, también los ocupados por una sesión del mismo hueco («Intercambiar») y, sin botón y con su motivo, los que no
/// se pueden elegir. Sin formulario: «Cancelar», deslizar hacia abajo o el escape de VoiceOver la cierran sin preguntar.
private struct MoveSheetView: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @Environment(\.dynamicTypeSize) private var typeSize
    let date: String
    let slot: String
    let pick: (String) -> Void  // el día elegido; se mueve al cerrarse la hoja
    @AccessibilityFocusState private var onTitle: Bool

    var body: some View {
        let _ = model.version
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.group) {
                    if let sheet = try? model.core.moveSheet(date: date, slot: slot) {
                        Text(sheet.title).font(.ui(.cardTitle, .heavy, relativeTo: .title2))
                            .accessibilityAddTraits(.isHeader).accessibilityFocused($onTitle)
                        Secondary(sheet.text)
                        ForEach(sheet.days, id: \.date) { d in
                            // Una fila, una acción, a la derecha; con letra de accesibilidad, debajo del día: en fila se partía a
                            // media palabra, como «Deshacer» en T2
                            let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: Space.tight))
                                : AnyLayout(HStackLayout(spacing: Space.inCard))
                            layout {
                                VStack(alignment: .leading, spacing: Space.hair) {
                                    // Sin acción, el día en gris: lo dicen también la falta de botón y el motivo (R9)
                                    Text(d.day).font(.ui(.body, .bold)).foregroundStyle(d.action == nil ? Palette.muted : Palette.text)
                                    Secondary(d.note)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                if let action = d.action {
                                    Button(action) { pick(d.date); dismiss() }
                                        .font(.ui(.body, .bold)).buttonStyle(TextActionStyle()).fixedSize()
                                        .frame(minWidth: 44, minHeight: 44).accessibilityLabel("\(action): \(d.day)")
                                }
                            }
                            .padding(.vertical, Space.tight)
                        }
                    }
                }.padding(Space.screenX)
            }
            .background(Palette.surface)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } } }  // sin formulario: solo elige un día
        }
        .presentationDetents([.medium, .large])
        .task {
            try? await Task.sleep(for: .milliseconds(600))  // tras subir la hoja: VoiceOver empieza por lo que se mueve (R9)
            onTitle = true
        }
    }
}

/// Sin plan y sin rutina hoy: la próxima, tus rutinas para hacer una hoy o «Entrenar sin rutina»; sin rutinas, crear la primera.
private struct NoRoutineToday: View {
    @EnvironmentObject var model: AppModel
    let next: String?
    @State private var creating = false  // el editor de rutina, aquí mismo (R3b C3: dos toques menos que pasar por Entrenar)

    private func start(_ routineId: String?) {
        model.run { model.strengthDate = try model.core.startWorkout(routineId: routineId).date }
    }

    var body: some View {
        let routines = model.core.routines
        Module {
            if routines.isEmpty {
                Text("Empieza por tu rutina").font(.cardTitle)
                Secondary("Apunta sus ejercicios y los días que la haces. Esos días te saldrá aquí, lista para empezar, y Brivel guardará cada serie.")
                Button { creating = true } label: { Text("Crear mi rutina").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
                Button { start(nil) } label: { Text(TextsKt.NO_ROUTINE_ACTION).frame(maxWidth: .infinity) }.buttonStyle(SecondaryStyle())
            } else {
                Text("Hoy no te toca rutina").font(.cardTitle)
                if let next { Secondary("\(next). \(TextsKt.NO_ROUTINE_TODAY)") }
                ForEach(routines, id: \.id) { r in
                    Button { start(r.id) } label: { Text("Hacer «\(r.name)» hoy").frame(maxWidth: .infinity) }.buttonStyle(SecondaryStyle())
                }
                Button { start(nil) } label: { Text(TextsKt.NO_ROUTINE_ACTION).frame(maxWidth: .infinity) }.buttonStyle(SecondaryStyle())
            }
        }
        .sheet(isPresented: $creating) { RoutineEditor(id: "") }
    }
}

/// El resultado de un test de campo (TEST_FIELDS): con él, cada sesión lleva su ritmo, sus vatios o su pulso.
private struct TestResultButton: View {
    @EnvironmentObject var model: AppModel
    let date: String
    let kind: String
    @State private var open = false
    @State private var main = ""
    @State private var hr = ""

    var body: some View {
        let fields = TextsKt.TEST_FIELDS[kind]
        let mainLabel = (fields?.first as? String) ?? "Resultado"
        let hrLabel = fields?.second as? String
        Button { main = ""; hr = ""; open = true } label: { Text("Apuntar el resultado").frame(maxWidth: .infinity) }
            .buttonStyle(PrimaryStyle())
            .alert("Resultado del test", isPresented: $open) {
                TextField(mainLabel, text: $main).keyboardType(.decimalPad)
                if let hrLabel { TextField(hrLabel, text: $hr).keyboardType(.numberPad) }
                Button("Guardar") {
                    let (m, h) = (main, hr)
                    model.run("Hecho: tus sesiones ya llevan cifras") {
                        try model.core.saveTestResult(date: date, kind: kind, main: m, hr: h.isEmpty ? nil : h)
                    }
                }
                Button("Cancelar", role: .cancel) {}
            } message: { Text(mainLabel) }
    }
}

/// Quien empieza: cómo fue su última carrera. Con las fáciles, Brivel aprende su ritmo suave (sin test).
private struct RateRunCard: View {
    @EnvironmentObject var model: AppModel
    let run: RunToRate

    var body: some View {
        Module {
            Text(run.question).font(.section)
            if let source = run.source { Source(text: source) }  // «Garmin [modelo]» bajo el título (normas de marca de Garmin)
            Text(run.detail).font(.mono(.body, relativeTo: .body))
            Flow(spacing: Space.row) {
                ForEach(FieldTestsKt.EFFORTS, id: \.self) { e in
                    Button(TextsKt.EFFORT_LABEL[e] ?? e) {
                        model.run { try model.show(model.core.rateRun(id: run.id, effort: e)) }
                    }.buttonStyle(SecondaryStyle())
                }
            }
            Secondary(run.note)
        }
    }
}
