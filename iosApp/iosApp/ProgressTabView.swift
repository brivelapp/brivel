import SwiftUI
import Shared

private let bodyKeys = ["sleep", "sleepScore", "deepSleep", "remSleep", "hrv", "restingHR", "spo2", "respiration", "stress", "weight", "bodyFat", "steps"]

/// Tu evolución: cómo está tu cuerpo frente a tu rango, tu forma y tu actividad (punto 8 de la revisión).
struct ProgressTabView: View {
    @EnvironmentObject var model: AppModel
    let openProfile: () -> Void
    @Binding var page: String?  // Medallas y Tus medidas tienen su pantalla (2026-11-23); la guarda RootView para restaurarla
    // Desde un widget de Hoy (R3a P2), además: "body/<métrica>" abre «Tu cuerpo» con esa métrica y "load", «Carga y frescura»
    var back: (() -> Void)? = nil  // abierto desde un widget de Hoy: «‹ Hoy» vuelve en un paso (regla K9 de R2)

    var body: some View {
        let _ = model.version
        let screen = model.core.progress()
        switch page {
        case "medals":
            // Restaurada sin medallas, la lista: una pantalla vacía no tendría «‹» para volver
            if let badges = screen.badges { SubScreen(title: "Medallas", back: { page = nil }) { BadgesSection(badges: badges) } } else { progressList(screen) }
        case "measures": SubScreen(title: "Tus medidas", back: { page = nil }) { MeasuresSection(screen: screen) }
        default: progressList(screen)
        }
    }

    @ViewBuilder private func progressList(_ screen: ProgressScreen) -> some View {
        let bodyMetrics = screen.metrics.filter { bodyKeys.contains($0.key) }
        let training = screen.metrics.filter { !bodyKeys.contains($0.key) }
        let last = screen.weeklyMinutes.last?.value ?? 0
        let metric = page?.hasPrefix("body/") == true ? page.map { String($0.dropFirst(5)) } : nil
        ScrollViewReader { proxy in
        ScrollView {
            VStack(alignment: .leading, spacing: Space.cards) {
                if let back { BackToToday(action: back) }
                ScreenTitle(text: "Progreso", subtitle: "Últimos 90 días")
                // Arriba, los cuatro que elige cada uno (decidido el 2026-11-23); debajo, cada parte plegada en una línea
                ProgressTiles()
                if !screen.linked {
                    Module {
                        Secondary("Para ver tu sueño, tu variabilidad del pulso, tu pulso en reposo o tu capacidad aeróbica, conecta Apple Salud (los datos de tu reloj o tu báscula en este iPhone) o tu cuenta de intervals.icu (gratis) en Perfil → Ajustes.")
                        Button("Ir a Ajustes", action: openProfile).buttonStyle(SecondaryStyle())
                    }
                }
                if let badges = screen.badges {
                    RowButton(title: "Medallas", value: badges.next.first.map { "La más cerca: \($0.title)" } ?? badges.nextLevel ?? "") { page = "medals" }
                }
                if screen.linked && !bodyMetrics.isEmpty {
                    Fold(title: "Tu cuerpo", line: bodyMetrics.prefix(3).map { $0.label }.joined(separator: ", ") + (bodyMetrics.count > 3 ? "…" : ""),
                         startOpen: metric != nil) {
                        Module {
                            TitleRow {
                                Text("Tu cuerpo").font(.section)
                            } trailing: {
                                Text("tu tendencia · la banda es tu rango").font(.caption12).foregroundStyle(Palette.muted)
                            }
                            ForEach(Array(bodyMetrics.enumerated()), id: \.offset) { i, m in
                                MetricRow(metric: m, first: i == 0, open: m.key == metric).id("metric-\(m.key)")
                            }
                        }
                    }
                    .id("cuerpo|\(page ?? "")")  // otro destino desde Hoy: el pliegue vuelve a empezar, abierto o no
                }
                if screen.linked && (screen.status != nil || !training.isEmpty) {
                    Fold(title: "Carga y frescura", line: screen.status?.label ?? training.prefix(3).map { $0.label }.joined(separator: ", "),
                         startOpen: page == "load") {
                        Module {
                            if let st = screen.status {
                                // El color sale del tono del núcleo y no de comparar la etiqueta (R8 P5)
                                Text("Estado: \(st.label.lowercased())").font(.section)
                                    .foregroundStyle(st.tone == .caution ? Palette.caution : Palette.text)
                                if let note = screen.garminNote { Source(text: note) }
                                Secondary(st.text)
                            }
                            // Las tres cifras en llano, sin la línea que hacía de 1,5 puntos un sismógrafo (R7 P4)
                            if !screen.load.isEmpty {
                                HStack(alignment: .top, spacing: Space.group) {
                                    ForEach(screen.load, id: \.label) { l in
                                        VStack(alignment: .leading, spacing: Space.hair) {
                                            Text(l.label).font(.caption12).foregroundStyle(Palette.muted)
                                            Text(l.value).font(.num(.m, .semibold, relativeTo: .title2))
                                            Text(l.detail).font(.caption12).foregroundStyle(Palette.muted)
                                        }.frame(maxWidth: .infinity, alignment: .leading)
                                    }
                                }
                                Secondary(screen.loadNote)
                            }
                            ForEach(Array(training.enumerated()), id: \.offset) { i, m in
                                MetricRow(metric: m, first: i == 0 && screen.status == nil)
                            }
                        }
                        .id("carga")
                    }
                    .id("carga|\(page ?? "")")
                }
                if screen.linked, let weekly = screen.weeklyChart {
                    let now = Int(weekly.bars.last?.minutes ?? 0)
                    Fold(title: "Minutos por semana", line: "Esta semana, \(now) de \(screen.weeklyTarget)") {
                        Module {
                            TitleRow {
                                Text("Actividad semanal").font(.section)
                            } trailing: {
                                Text("\(now) / \(screen.weeklyTarget) min").font(.mono(.body, .semibold))
                            }
                            ProgressLine(fraction: Double(now) / Double(screen.weeklyTarget))
                            // La frase ya contesta; la gráfica es el detalle (R7 P5)
                            Text(weekly.summary).font(.body15)
                            Secondary(screen.weeklyTargetNote)
                            Bars(weekly: weekly)
                        }
                    }
                }
                if !screen.predictions.isEmpty {
                    Fold(title: "Predicciones de carrera", line: screen.predictions.prefix(2).map { "\($0.distance) \($0.time)" }.joined(separator: " · ")) {
                        Module {
                            Text("Tiempos previstos").font(.section)
                            if let note = screen.garminNote { Source(text: note) }
                            ForEach(screen.predictions, id: \.distance) { p in
                                HStack {
                                    Text(p.distance).font(.body15)
                                    Spacer()
                                    Text(p.time).font(.mono(.body, .semibold))
                                }
                            }
                            if let source = screen.predictionSource { Secondary("Calculado con \(source) (fórmula de Daniels).") }
                        }
                    }
                }
                if !screen.recent.isEmpty {
                    Fold(title: "Actividades recientes", line: screen.recent.first?.title) {
                        Module {
                            Text("Tus últimos entrenamientos").font(.section)
                            ForEach(Array(screen.recent.enumerated()), id: \.offset) { _, r in RecentRow(activity: r) }
                        }
                    }
                }
                if !screen.curves.isEmpty {
                    Fold(title: "Curvas de ritmo y potencia", line: screen.curves.map { $0.title }.joined(separator: " · ")) { CurvesSection(curves: screen.curves) }
                }
                RowButton(title: "Tus medidas", value: screen.measures.isEmpty ? "Apunta tu peso o tus perímetros" : screen.measures.map { $0.label }.joined(separator: ", ")) { page = "measures" }
                // Sin récords no se abre una pantalla vacía: la fila lo dice y no lleva flecha
                if screen.strengthRecords.isEmpty && screen.milestones.isEmpty {
                    Module {
                        Text("Récords y marcas").font(.section)
                        Secondary(TextsKt.EMPTY_RECORDS)
                    }
                } else {
                    Fold(title: "Récords y marcas", line: screen.strengthRecords.first?.title ?? screen.milestones.first?.title) { MilestonesSection(screen: screen) }
                }
            }.padding(.horizontal, Space.screenX).padding(.vertical, Space.screenY)
        }
        // Desde Hoy, baja hasta la métrica o «Carga y frescura» una vez abierto el pliegue (R3a P2)
        .task(id: page) {
            guard let page, page == "load" || page.hasPrefix("body/") else { return }
            try? await Task.sleep(for: .milliseconds(350))
            withAnimation(Motion.medium) { proxy.scrollTo(page == "load" ? "carga" : "metric-\(page.dropFirst(5))", anchor: .top) }
        }
        }
        .background(Palette.bg)
        .keyboardDone()
    }
}

/// Los cuatro de arriba; «Editar» abre la lista para elegir otros cuatro.
private struct ProgressTiles: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dynamicTypeSize) private var typeSize
    @State private var editing: [String]? = nil

    var body: some View {
        let _ = model.version
        let tiles = model.core.progressTiles()
        VStack(alignment: .leading, spacing: Space.group) {
            HStack { Spacer(); Button("Editar") { editing = tiles.map { $0.key } }.buttonStyle(TextActionStyle()) }
            let columns = typeSize.isAccessibilitySize ? 1 : 2
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Space.group, alignment: .top), count: columns), spacing: Space.group) {
                ForEach(tiles, id: \.key) { t in
                    // La tesela abre su métrica, con «Tu cuerpo» y la fila ya desplegadas: la VFC a 90 días baja de 4
                    // toques a 2 (R3c P5, UX-R03c-004). El destino lo da el núcleo (widgetTarget en Widgets.kt)
                    Module {
                        Text(t.title).font(.section)
                        if let value = t.value {
                            (Text(value).font(.num(.m, .semibold, relativeTo: .title2))
                                + Text(t.unit.isEmpty ? "" : " \(t.unit)").font(.mono(.label, relativeTo: .footnote)).foregroundColor(Palette.muted))
                            if let detail = t.detail { Secondary(detail) }
                        } else {
                            Secondary(t.empty ?? "")
                        }
                    }.frame(maxHeight: .infinity, alignment: .top)
                        .contentShape(Rectangle())
                        .onTapGesture { if let route = t.target { model.open(route) } }
                        .accessibilityElement(children: .combine)
                        .accessibilityAddTraits(t.target != nil ? .isButton : [])
                }
            }
        }
        .sheet(isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } })) {
            NavigationStack {
                ScrollView {
                    VStack(alignment: .leading, spacing: Space.group) {
                        Secondary("Los cuatro de arriba en Progreso. Lo que no elijas sigue debajo. \(editing?.count ?? 0) de 4.")
                        Flow(spacing: Space.row) {
                            ForEach(model.core.tileChoices(), id: \.key) { c in
                                Chip(label: c.title, selected: editing?.contains(c.key) == true) {
                                    guard var e = editing else { return }
                                    if let i = e.firstIndex(of: c.key) { e.remove(at: i) } else if e.count < 4 { e.append(c.key) }
                                    editing = e
                                }
                            }
                        }
                    }.padding(Space.screenX)
                }
                .background(Palette.surface)
                .navigationTitle("Elige 4").navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("Listo") {
                            let keys = editing ?? []
                            editing = nil
                            model.run { try model.core.setProgressTiles(keys: keys) }
                        }.disabled(editing?.count != 4)
                    }
                }
            }
        }
    }
}

/// Con un decimal: en una medida o un 1RM, medio centímetro o medio kilo cuentan.
func oneDecimal(_ v: Double?) -> String {
    guard let v else { return "—" }
    let r = (v * 10).rounded() / 10
    return (r == r.rounded() ? String(Int(r)) : String(format: "%.1f", r)).replacingOccurrences(of: ".", with: ",")
}

/// Medidas corporales apuntadas a mano (Training.kt): su evolución y el formulario para apuntar la de hoy.
private struct MeasuresSection: View {
    @EnvironmentObject var model: AppModel
    let screen: ProgressScreen
    @State private var kind = TrainingKt.MEASURE_KINDS.first ?? "weight"
    @State private var value = ""
    @State private var error: String?  // por qué no vale lo escrito, junto al campo (UX T6, P10)
    @FocusState private var focused: Bool

    /// Apunta la medida; si no vale, el error del núcleo junto al campo y el foco vuelve a él.
    private func submit() {
        let v = Double(value.replacingOccurrences(of: ",", with: "."))
        if let text = TrainingKt.MEASURES[kind]?.error(value: v.map { KotlinDouble(double: $0) }) {
            error = text
            focused = true
            model.announce(text)
            return
        }
        guard let v else { return }  // el núcleo ya dio error si no era un número
        error = nil
        model.run("Medida apuntada") {
            try model.core.logMeasure(kind: kind, value: v)
            value = ""
        }
    }

    var body: some View {
        let measure = TrainingKt.MEASURES[kind]
        Module {
            ChipChoice(title: "Medida", options: TrainingKt.MEASURE_KINDS.map { ($0, TrainingKt.MEASURES[$0]?.label ?? $0) }, selection: $kind)
            TextField("Valor (\(measure?.unit ?? ""))", text: $value).keyboardType(.decimalPad).textFieldStyle(.roundedBorder)
                .font(.num(.m, .semibold)).focused($focused).submitLabel(.done).onSubmit(submit)
                .onChange(of: value) { _, _ in error = nil }
                .onChange(of: kind) { _, _ in error = nil }
                .accessibilityHint(measure?.rangeText ?? "")
            if let error {
                Secondary(error, color: Palette.danger)
            } else if let measure {
                Secondary(measure.rangeText)
            }
            Button(action: submit) { Text("Apuntar").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
            if !screen.measures.isEmpty { Text("Últimas").font(.section) }
            ForEach(Array(screen.measures.enumerated()), id: \.offset) { i, m in MetricRow(metric: m, first: i == 0) }
        }
        // `-measureError YES` al lanzar: un peso de 5 kg ya apuntado, para ver el error junto al campo en las capturas del CI
        .onAppear { if UserDefaults.standard.bool(forKey: "measureError") { value = "5"; submit() } }
    }
}

/// Mejores marcas, semanas seguidas cumpliendo la OMS y récords de fuerza; los umbrales, aparte (como web/src/Progress.tsx).
private struct MilestonesSection: View {
    let screen: ProgressScreen

    private func line(_ title: String, _ detail: String?, _ value: String) -> some View {
        HStack(spacing: Space.inCard) {
            VStack(alignment: .leading, spacing: Space.hair) {
                Text(title).font(.body15)
                if let detail { Text(detail).font(.caption12).foregroundStyle(Palette.muted) }
            }
            Spacer()
            Text(value).font(.mono(.body, .semibold)).fixedSize()
        }
    }

    var body: some View {
        if !screen.milestones.isEmpty || !screen.strengthRecords.isEmpty {
            Module {
                Text("Tus hitos").font(.section)
                ForEach(screen.milestones, id: \.title) { m in
                    line(m.title, [m.date.map { ScreensKt.dateLabel(date: $0) }, m.source].compactMap { $0 }.joined(separator: " · ").nilIfEmpty, m.value)
                }
                if !screen.strengthRecords.isEmpty { Secondary("Lo más pesado que has levantado en cada ejercicio") }
                ForEach(screen.strengthRecords, id: \.title) { m in line(m.title, m.date.map { ScreensKt.dateLabel(date: $0) }, m.value) }
            }
        }
        if !screen.thresholds.isEmpty {
            Module {
                Text("Tus umbrales").font(.section)
                Secondary("De intervals.icu: con ellos salen tus zonas. Cámbialos allí si haces un test.")
                ForEach(screen.thresholds, id: \.label) { t in line(t.label, t.explanation, t.value) }
            }
        }
    }
}

private extension String {
    var nilIfEmpty: String? { isEmpty ? nil : self }
}

/// Un entrenamiento: al tocarlo, lo medido y los minutos en cada zona.
private struct RecentRow: View {
    let activity: RecentActivity
    @State private var open = false
    @State private var detail = false

    var body: some View {
        VStack(alignment: .leading, spacing: Space.tight) {
            HStack(spacing: Space.inCard) {
                SportBadge(sport: activity.sport, size: 32)
                VStack(alignment: .leading) {
                    Text(activity.title).font(.ui(.body, .semibold, relativeTo: .subheadline))
                    if let source = activity.source { Source(text: source) }
                    Text(ScreensKt.dateLabel(date: activity.date)).font(.caption12).foregroundStyle(Palette.muted)
                }
                Spacer()
                RowChevron(open: open)
                Text("\(activity.minutes) min").font(.mono(.body))
            }
            if open {
                if activity.own != nil {
                    Button { detail = true } label: {
                        HStack(spacing: Space.hair) { Text("Ver la actividad"); Glyph(name: "chevron_right", size: 18, color: Palette.ok).accessibilityHidden(true) }
                            .frame(minHeight: 44)
                    }
                    .font(.ui(.secondary, .bold)).buttonStyle(TextActionStyle()).accessibilityLabel("Ver la actividad: \(activity.title)")
                }
                if let text = activity.detail { Secondary(text) }
                Zones(rows: activity.zones)
            }
        }
        .contentShape(Rectangle())
        .onTapGesture { open.toggle() }
        .sheet(isPresented: $detail) { if let id = activity.own { ActivitySheet(id: id) } }
    }
}

/// Un indicador: valor, barra frente a tu rango y una frase; al tocarlo, su evolución y qué significa.
struct MetricRow: View {
    let metric: Metric
    let first: Bool
    @State private var open: Bool

    /// `open`: desplegada al aparecer (la métrica de un widget de Hoy, R3a P2).
    init(metric: Metric, first: Bool, open: Bool = false) {
        self.metric = metric
        self.first = first
        _open = State(initialValue: open)
    }

    var body: some View {
        let judged = metric.judged?.doubleValue
        let low = metric.normalLow?.doubleValue
        let high = metric.normalHigh?.doubleValue
        VStack(alignment: .leading, spacing: Space.text) {
            if !first { Rectangle().fill(Palette.chip).frame(height: 1).padding(.bottom, Space.text) }
            HStack(alignment: .bottom) {
                Text(metric.label).font(.ui(.body, .semibold, relativeTo: .subheadline))
                Spacer()
                Text(metric.valueText).font(.mono(.body, .semibold))
                RowChevron(open: open)
            }
            if let source = metric.source { Source(text: source) }
            // La cifra grande es la tendencia; el dato del día va debajo, con su fecha si la media se corta (R7 P1)
            if let note = metric.valueNote { Text(note).font(.caption12).foregroundStyle(Palette.muted) }
            if let low, let high, let judged, metric.rangeText != nil {
                let values = metric.points.map { $0.value }
                let lo = min(low, values.min() ?? low)
                let hi = max(high, values.max() ?? high)
                let pad = (hi - lo) * 0.15
                let warn = metric.rangeTone == .caution
                RangeBar(value: judged, low: low, high: high, domainMin: lo - pad, domainMax: hi + pad, good: !warn)
                // El estado, la frase y el color los da el núcleo (decisión 8 del director): aquí no se calcula nada
                if let text = metric.rangeText {
                    Text(text).font(.caption12).foregroundStyle(warn ? Palette.caution : Palette.muted)
                }
            }
            if let change = metric.change {
                let good = metric.changeGood?.boolValue
                Text(change).font(.ui(.label, good == nil ? .regular : .semibold, relativeTo: .caption))
                    .foregroundStyle(good == true ? Palette.ok : good == false ? Palette.caution : Palette.muted)
            }
            if open {
                TrendChart(metric: metric, low: low, high: high)
                Secondary(metric.explanation)
            }
        }
        .contentShape(Rectangle())
        .onTapGesture { open.toggle() }
    }
}

/// «Tu tendencia» (2026-12-01): cada día en gris, la media de 7 días encima y lo habitual en ti de fondo.
private struct TrendChart: View {
    let metric: Metric
    let low: Double?
    let high: Double?
    @State private var days = 30  // empieza en 30 en las dos listas (CHART_DAYS y MEASURE_DAYS en el núcleo)

    var body: some View {
        // La ventana, el resumen para el lector y los pies los da el núcleo (chartView en Charts.kt)
        let view = ChartsKt.chartView(m: metric, days: Int32(days))
        let shown = view.points
        let points = shown.map { $0.value }
        let index = Dictionary(uniqueKeysWithValues: shown.enumerated().map { ($1.date, $0) })
        let trend = view.trend.compactMap { p in index[p.date].map { ($0, p.value) } }
        let values = points + trend.map { $0.1 }
        let min0 = min(values.min() ?? 0, low ?? .infinity), max0 = max(values.max() ?? 1, high ?? -.infinity)
        let pad = max((max0 - min0) * 0.08, 0.001)
        let periods = metric.key.hasPrefix("measure-") ? ChartsKt.MEASURE_DAYS : ScreensKt.CHART_DAYS
        VStack(alignment: .leading, spacing: Space.text) {
            FitRow {
                ForEach(periods, id: \.self) { n in
                    Chip(label: ChartsKt.chartPeriodLabel(days: n.int32Value), selected: days == n.intValue) { days = n.intValue }
                }
            }
            // Nadie se queda delante de una gráfica en blanco: se dice por qué y qué hacer (UX-R07-018)
            if let empty = view.empty { Secondary(empty) }
            if points.count > 1 {
            Canvas { context, size in
                let inset = 6.0  // el punto final no se corta
                let x = { (i: Int) in inset + (size.width - 2 * inset) * Double(i) / Double(max(points.count - 1, 1)) }
                let y = { (v: Double) in size.height * (1 - (v - (min0 - pad)) / (max0 - min0 + 2 * pad)) }
                if let low, let high {
                    context.fill(Path(roundedRect: CGRect(x: 0, y: y(high), width: size.width, height: y(low) - y(high)), cornerRadius: Radius.mark), with: .color(Palette.band))
                }
                let r = points.count <= 10 ? 3.5 : 2.0  // con 7 días, puntos más grandes
                for (i, v) in points.enumerated() {
                    context.fill(Path(ellipseIn: CGRect(x: x(i) - r, y: y(v) - r, width: 2 * r, height: 2 * r)), with: .color(Palette.muted.opacity(0.45)))
                }
                if trend.count > 1 {
                    var line = Path()
                    for (k, t) in trend.enumerated() {
                        let pt = CGPoint(x: x(t.0), y: y(t.1))
                        if k == 0 { line.move(to: pt) } else { line.addLine(to: pt) }
                    }
                    context.stroke(line, with: .color(Palette.ok), style: StrokeStyle(lineWidth: 3, lineCap: .round, lineJoin: .round))
                }
                if let last = trend.last {
                    let c = CGPoint(x: x(last.0), y: y(last.1))
                    context.fill(Path(ellipseIn: CGRect(x: c.x - 5.5, y: c.y - 5.5, width: 11, height: 11)), with: .color(Palette.surface))
                    context.fill(Path(ellipseIn: CGRect(x: c.x - 4, y: c.y - 4, width: 8, height: 8)), with: .color(Palette.ok))
                }
            }
            // El resumen es el nombre de la gráfica; antes estaba oculta al lector (UX-R07-006)
            .frame(height: 96).accessibilityElement().accessibilityLabel(view.summary)
            HStack {
                Text(view.fromLabel)
                Spacer()
                Text(view.toLabel)
            }.font(.mono(.caption, relativeTo: .caption)).foregroundStyle(Palette.muted)
            FitRow(spacing: Space.cards) {
                if trend.count > 1 { LegendKey(color: Palette.ok, width: 14, height: 3, label: "Tu tendencia") }
                LegendKey(color: Palette.muted.opacity(0.6), width: 6, height: 6, label: "Cada día")
                if low != nil && high != nil { LegendKey(color: Palette.band, width: 14, height: 10, label: "Tu rango") }
            }
            }
        }
    }
}

private struct LegendKey: View {
    let color: Color
    let width: CGFloat
    let height: CGFloat
    let label: String

    var body: some View {
        HStack(spacing: Space.text) {
            RoundedRectangle(cornerRadius: Radius.mark).fill(color).frame(width: width, height: height)
            Text(label).font(.caption12).foregroundStyle(Palette.muted)
        }
    }
}

struct Sparkline: View {
    let values: [Double]
    let low: Double?
    let high: Double?
    let color: Color
    let label: String

    var body: some View {
        GeometryReader { geo in
            let lo = min(values.min() ?? 0, low ?? .infinity)
            let hi = max(values.max() ?? 1, high ?? -.infinity)
            let span = max(hi - lo, 1)
            let y = { (v: Double) in geo.size.height * (1 - (v - lo) / span) }
            ZStack {
                if let low, let high {
                    Rectangle().fill(Palette.band)
                        .frame(height: y(low) - y(high)).position(x: geo.size.width / 2, y: (y(low) + y(high)) / 2)
                }
                Path { p in
                    for (i, v) in values.enumerated() {
                        let pt = CGPoint(x: geo.size.width * Double(i) / Double(max(values.count - 1, 1)), y: y(v))
                        if i == 0 { p.move(to: pt) } else { p.addLine(to: pt) }
                    }
                }.stroke(color, style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
            }
            .accessibilityElement()
            .accessibilityLabel(label)
        }
    }
}

/// Las semanas: cumplida rellena, por debajo con contorno y la de ahora discontinua (R7 P5).
private struct Bars: View {
    let weekly: WeeklyChart

    @ViewBuilder private func bar(_ b: WeekBar, _ height: CGFloat) -> some View {
        let shape = RoundedRectangle(cornerRadius: Radius.mark)
        if b.state == .done {
            shape.fill(Palette.ok).frame(height: height)
        } else if b.state == .current {
            shape.strokeBorder(Palette.ok, style: StrokeStyle(lineWidth: 2, dash: [4, 3])).frame(height: height)
        } else {
            shape.strokeBorder(Palette.muted, lineWidth: 2).frame(height: height)
        }
    }

    var body: some View {
        if weekly.bars.isEmpty {
            Secondary(weekly.summary)
        } else {
            let top = CGFloat(max(Int(weekly.top), 1))
            GeometryReader { geo in
                HStack(alignment: .bottom, spacing: Space.tight) {
                    ForEach(weekly.bars, id: \.date) { b in
                        bar(b, geo.size.height * CGFloat(Int(b.minutes)) / top).frame(maxWidth: .infinity)
                    }
                }
                .frame(maxHeight: .infinity, alignment: .bottom)
                .overlay(alignment: .topTrailing) {
                    ZStack(alignment: .topTrailing) {
                        Rectangle().fill(Palette.muted).frame(height: 1)
                        Text("\(weekly.target)").font(.caption12).foregroundStyle(Palette.muted).offset(y: -14)
                    }.offset(y: geo.size.height * (1 - CGFloat(Int(weekly.target)) / top))
                }
            }
            .frame(height: 96)
            .accessibilityElement()
            .accessibilityLabel(weekly.summary)
            HStack {
                ForEach(Array(weekly.labels.enumerated()), id: \.offset) { i, l in
                    if i > 0 { Spacer() }
                    Text(l)
                }
            }.font(.mono(.caption, relativeTo: .caption)).foregroundStyle(Palette.muted)
            FitRow(spacing: Space.cards) {
                LegendKey(color: Palette.ok, width: 14, height: 10, label: "Cumplida")
                LegendKey(color: Palette.muted, width: 14, height: 10, label: "Por debajo")
                LegendKey(color: Palette.ok, width: 14, height: 10, label: "En curso")
            }
        }
    }
}
