import SwiftUI
import UniformTypeIdentifiers
import Shared

// Actividades propias (grabar con el GPS, importar un archivo FIT, GPX o TCX y ver su detalle), material con sus kilómetros y
// medallas, como Activities.kt de Android y web/src/Activities.tsx: lo calcula el núcleo y aquí solo se pinta.

/// Una línea del núcleo (puntos dentro de un cuadrado de lado 1) estirada al tamaño que se le dé.
struct LineShape: Shape {
    let points: [XY]
    func path(in rect: CGRect) -> Path {
        var path = Path()
        for (i, p) in points.enumerated() {
            let c = CGPoint(x: rect.minX + CGFloat(p.x) * rect.width, y: rect.minY + CGFloat(p.y) * rect.height)
            if i == 0 { path.move(to: c) } else { path.addLine(to: c) }
        }
        return path
    }
}

/// Una línea en tramos: cada tramo es un trozo en marcha, y la pausa queda en blanco (R7 P10).
struct LineChart: View {
    let lines: [[XY]]
    let label: String
    var body: some View {
        ZStack {
            ForEach(Array(lines.enumerated()), id: \.offset) { _, points in
                LineShape(points: points).stroke(Palette.ok, style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
            }
        }
        .accessibilityElement()
        .accessibilityLabel(label)
    }
}

private struct TableRow: View {
    let cells: [String]
    var header = false
    var body: some View {
        HStack(spacing: Space.tight) {
            ForEach(Array(cells.enumerated()), id: \.offset) { _, c in
                Text(c).font(header ? .caption12 : .mono(.secondary)).foregroundStyle(header ? Palette.muted : Palette.text)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
    }
}

/// «Tiempo en zonas» por filas, con su nombre llano y su cifra: la barra sola no se leía (R7 P7).
struct Zones: View {
    let rows: [ZoneRow]
    var meanings = false  // el detalle de una actividad añade qué se siente en cada zona
    var body: some View {
        let most = max(rows.map { Int($0.minutes) }.max() ?? 1, 1)
        VStack(alignment: .leading, spacing: Space.text) {
            ForEach(rows, id: \.label) { r in
                let name = VStack(alignment: .leading, spacing: 0) {
                    Text(r.label).font(.ui(.caption, r.top ? .semibold : .regular, relativeTo: .caption))
                    if meanings && !r.meaning.isEmpty { Text(r.meaning).font(.caption12).foregroundStyle(Palette.muted) }
                }.frame(maxWidth: .infinity, alignment: .leading)
                let bar = GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule().fill(Palette.chip)
                        Capsule().fill(Palette.zones[r.zone()] ?? Palette.ok)
                            .frame(width: geo.size.width * CGFloat(Int(r.minutes)) / CGFloat(most))
                    }
                }.frame(height: 10).frame(maxWidth: .infinity)
                let amount = Text(r.text).font(.mono(.caption)).foregroundStyle(Palette.muted).fixedSize()
                if meanings {
                    // Con su frase el nombre necesita todo el ancho: la barra y la cifra van debajo
                    VStack(alignment: .leading, spacing: Space.tight) { name; HStack(spacing: Space.inCard) { bar; amount } }
                } else {
                    HStack(spacing: Space.inCard) { name; bar; amount }
                }
            }
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(ChartsKt.zonesSummary(rows: rows))
    }
}

/// El detalle de una actividad propia, en una hoja.
struct ActivitySheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let id: String

    var body: some View {
        ScrollView {
            if let a = model.core.activity(id: id) {
                content(a)
            } else {
                Secondary("Esta actividad ya no está.").padding(Space.screenX)
            }
        }
        .background(Palette.surface)
    }

    @ViewBuilder
    private func content(_ a: ActivityScreen) -> some View {
        VStack(alignment: .leading, spacing: Space.group) {
            Text(a.title).font(.screenTitle)
            Secondary("\(a.dateLabel) · \(a.source)")
            // Dos columnas; si con letra grande una cifra no cabe entera en media pantalla, una: la unidad no se parte
            ViewThatFits(in: .horizontal) {
                stats(a, columns: 2)
                stats(a, columns: 1)
            }
            // Orden de la pantalla (decisión C, 2026-12-16): cifras → vueltas → zonas → gráficas → recorrido → mejores marcas → material → borrar
            if !a.laps.isEmpty {
                Text("Vueltas").font(.section)
                ForEach(a.laps, id: \.n) { l in LapCard(lap: l, sport: a.sport) }
            }
            if !a.zones.isEmpty {
                Text(a.zonesTitle).font(.section)
                Zones(rows: a.zones, meanings: true)
            }
            ForEach(a.charts, id: \.label) { c in
                // Una serie constante se dice entera, sin rango («140 ppm todo el rato»); la que cambia lleva «bajo – alto»
                TitleRow { Text(c.label).font(.body15) } trailing: {
                    if c.constant == nil && !c.low.isEmpty { Text("\(c.low) – \(c.high)").font(.mono(.caption)).foregroundStyle(Palette.muted) }
                }
                if let constant = c.constant {
                    Secondary(constant)
                } else {
                    LineChart(lines: c.lines, label: c.summary).frame(height: 56)
                    HStack {
                        Text(c.from)
                        Spacer()
                        Text(c.to)
                    }.font(.mono(.caption)).foregroundStyle(Palette.muted)
                }
            }
            if a.charts.isEmpty {
                Secondary(a.note ?? "Las gráficas y el recorrido se quedan en el dispositivo que importó o grabó la actividad; aquí está su resumen.")
            }
            if !a.track.isEmpty {
                LineChart(lines: [a.track], label: a.trackSummary.isEmpty ? "Recorrido" : a.trackSummary).aspectRatio(1, contentMode: .fit).frame(maxWidth: 280).frame(maxWidth: .infinity)
                Source(text: "El recorrido, sin mapa de fondo. Solo está en este iPhone.")
            }
            if !a.bests.isEmpty {
                Text(a.bestsTitle).font(.section)
                ForEach(a.bests, id: \.label) { b in
                    TitleRow { Text(b.label).font(.body15) } trailing: { Text(b.value).font(.mono(.body)) }
                }
            }
            if let gear = a.gear { Secondary("Material: \(gear)") }
            Button { dismiss() } label: { Text("Cerrar").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
            // Sin confirmación: se borra y el aviso, con «Deshacer», dice todo lo que se lleva (decisión D, 2026-12-16)
            if a.deletable { Button("Borrar la actividad") { model.run { model.core.deleteActivity(id: id) }; dismiss() }.buttonStyle(TextActionStyle()) }
        }.padding(Space.screenX)
    }

    private func stats(_ a: ActivityScreen, columns: Int) -> some View {
        let items = a.stats
        return VStack(alignment: .leading, spacing: Space.inCard) {
            ForEach(Array(stride(from: 0, to: items.count, by: columns)), id: \.self) { start in
                HStack(alignment: .top, spacing: Space.group) {
                    ForEach(Array(items[start..<min(start + columns, items.count)]), id: \.label) { s in
                        VStack(alignment: .leading) {
                            Text(s.label).font(.caption12).foregroundStyle(Palette.muted).fixedSize(horizontal: true, vertical: false)
                            Text(s.value).font(.num(.s, .semibold)).fixedSize(horizontal: true, vertical: false)
                        }.frame(maxWidth: .infinity, alignment: .leading)
                    }
                    if items.count - start < columns { Spacer(minLength: 0).frame(maxWidth: .infinity) }
                }
            }
        }
    }
}

/// Una vuelta como tarjeta: cada dato en su línea y, si con letra grande no caben el nombre y la cifra, la cifra baja; la unidad no se parte.
private struct LapCard: View {
    let lap: LapRow
    let sport: String
    var body: some View {
        let pulse = lap.hr == "–" ? lap.hr : FormatsKt.unitText(value: lap.hr, unit: "ppm")
        let rows: [(String, String)] = [("Distancia", lap.distance), (sport == "cycling" ? "Velocidad" : "Ritmo", lap.pace), ("Pulso", pulse)]
        VStack(alignment: .leading, spacing: Space.tight) {
            TitleRow { Text("Vuelta \(lap.n)").font(.ui(.body, .semibold, relativeTo: .subheadline)) } trailing: { Text(lap.time).font(.mono(.body)) }
            ForEach(rows, id: \.0) { r in
                TitleRow { Text(r.0).font(.caption12).foregroundStyle(Palette.muted) } trailing: { Text(r.1).font(.mono(.secondary)) }
            }
        }
        .padding(Space.inCard).frame(maxWidth: .infinity, alignment: .leading)
        .background(Palette.bg).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
        .accessibilityElement(children: .combine).accessibilityLabel(lap.label)
    }
}

/// Entrenar: las actividades propias y el botón de importar un archivo de actividad.
struct ActivitiesSection: View {
    @EnvironmentObject var model: AppModel
    // Como `adding` en Material o `editing` en Rutinas: la hoja tiene que estar pedida ya cuando la pantalla se pinta.
    // Pedirla después, desde `.task` o `.onAppear`, no la abría y la captura del CI salía con la lista (2026-12-23)
    @State private var open: String? = ActivitiesSection.launchOpen
    @State private var all = false
    @State private var importing = false
    @State private var files: [URL] = []  // los elegidos, que importa `.task(id: files)`
    @State private var busy: String?  // «Importando 2 de 3…» en el botón mientras importa (R3b C5)

    /// `-activity YES`: la actividad que abre el CI, que deja puesta `BrivelApp` al arrancar; se gasta al cerrar la hoja,
    /// porque el `init` de una vista puede correr varias veces antes de que se quede una.
    static var launchOpen: String?

    /// Una salida en bici de 15 min con 3 vueltas, un circuito y pulso que sube, para `-activity YES` (el GPX no trae vueltas: TCX).
    static let sample: String = {
        let laps = (0..<3).map { l -> String in
            let points = (0..<60).map { i -> String in
                let t = l * 300 + i * 5
                let ang = Double(t) / 900 * 2 * Double.pi
                let time = String(format: "2026-11-16T07:%02d:%02dZ", t / 60, t % 60)
                return "<Trackpoint><Time>\(time)</Time><Position><LatitudeDegrees>\(38.6 + 0.01 * sin(ang))</LatitudeDegrees><LongitudeDegrees>\(-0.1 + 0.01 * cos(ang))</LongitudeDegrees></Position><AltitudeMeters>\(100 + 10 * sin(ang * 2))</AltitudeMeters><DistanceMeters>\(Double(t) * 8)</DistanceMeters><HeartRateBpm><Value>\(120 + t / 10 + i % 7)</Value></HeartRateBpm></Trackpoint>"
            }.joined()
            return "<Lap StartTime=\"2026-11-16T07:00:00Z\"><TotalTimeSeconds>300</TotalTimeSeconds><DistanceMeters>2400</DistanceMeters><AverageHeartRateBpm><Value>\(130 + l * 15)</Value></AverageHeartRateBpm><Track>\(points)</Track></Lap>"
        }.joined()
        return "<?xml version=\"1.0\"?><TrainingCenterDatabase><Activities><Activity Sport=\"Biking\"><Id>2026-11-16T07:00:00Z</Id>\(laps)</Activity></Activities></TrainingCenterDatabase>"
    }()

    /// Uno o varios archivos, uno a uno: con uno se abre la actividad; con varios, la lista y el aviso de cuántas, con un
    /// error por archivo. En el hilo principal, como todo el núcleo (su caché no es para dos hilos, BrivelApp.kt `memo`):
    /// antes de cada uno se cede un momento para que se pinte el indicador.
    private func load(_ urls: [URL]) async {
        guard !urls.isEmpty else { return }
        var id: String?
        var ok = 0
        var errors: [String] = []
        for (i, url) in urls.enumerated() {
            let progress = TextsKt.importingText(n: Int32(clamping: i + 1), of: Int32(clamping: urls.count))
            busy = progress
            if urls.count > 1 { model.announce(progress) }  // VoiceOver oye por cuál va (R9)
            try? await Task.sleep(for: .milliseconds(50))
            let scoped = url.startAccessingSecurityScopedResource()
            defer { if scoped { url.stopAccessingSecurityScopedResource() } }
            do {
                // Antes de abrirlo: un archivo enorme elegido sin querer agotaría la memoria
                if let size = try url.resourceValues(forKeys: [.fileSizeKey]).fileSize, size > Int(GpxKt.MAX_IMPORT_BYTES) {
                    errors.append(GpxKt.IMPORT_TOO_BIG)
                    continue
                }
                id = try model.core.importFitBase64(text: try Data(contentsOf: url).base64EncodedString())
                ok += 1
            } catch {
                errors.append(urls.count > 1 ? "\(url.lastPathComponent): \(error.localizedDescription)" : error.localizedDescription)
            }
        }
        busy = nil
        files = []
        if urls.count == 1, let id { open = id }
        model.run(((ok > 0 ? [TextsKt.importedText(count: Int32(clamping: ok))] : []) + errors).joined(separator: ". ")) {}
    }

    var body: some View {
        let _ = model.version
        let rows = model.core.activities()
        Module {
            // Ocupado y no desactivado mientras importa: desactivarlo le quitaría el foco (R9)
            Button { if busy == nil { importing = true } } label: {
                HStack(spacing: Space.row) {
                    if busy != nil { ProgressView().controlSize(.small) }
                    Text(busy ?? "Importar archivos FIT, GPX o TCX")
                }.frame(maxWidth: .infinity)
            }.buttonStyle(SecondaryStyle())
            if rows.isEmpty { Secondary("Aún no tienes ninguna. Cuentan en tu plan y en Progreso como las del reloj.") }
            ForEach(all ? rows : Array(rows.prefix(5)), id: \.id) { r in
                Button { open = r.id } label: {
                    HStack(spacing: Space.inCard) {
                        SportBadge(sport: r.sport, size: 32)
                        VStack(alignment: .leading) {
                            Text(r.title).font(.ui(.body, .semibold, relativeTo: .subheadline))
                            Text([ScreensKt.dateLabel(date: r.date), r.detail].compactMap { $0 }.joined(separator: " · "))
                                .font(.caption12).foregroundStyle(Palette.muted).multilineTextAlignment(.leading)
                        }
                        Spacer()
                        RowChevron()
                    }
                }.buttonStyle(RowStyle())
            }
            if !all && rows.count > 5 { Button("Ver las \(rows.count)") { all = true }.buttonStyle(TextActionStyle()) }
        }
        // Sin tipos propios: el sistema da los .fit como datos sin más y filtrar los escondería; se valida el contenido (R12)
        .fileImporter(isPresented: $importing, allowedContentTypes: [.data], allowsMultipleSelection: true) { result in
            if case .success(let urls) = result, busy == nil { files = urls }
        }
        .task(id: files) { await load(files) }
        .sheet(isPresented: Binding(get: { open != nil }, set: { if !$0 { open = nil; Self.launchOpen = nil } })) {
            if let id = open { ActivitySheet(id: id) }
        }
    }
}

/// Entrenar: grabar una carrera, una salida en bici o una caminata con el GPS del iPhone.
struct RecordSection: View {
    @EnvironmentObject var model: AppModel
    @State private var sport = RecorderKt.RECORD_SPORTS.first ?? "running"
    @State private var confirmDiscard = false
    @State private var opened: String?

    private func now() -> Int64 { Int64(Date().timeIntervalSince1970) }

    var body: some View {
        let _ = model.version
        Module {
            if model.core.recordingView(time: now()) == nil {
                Secondary("La ubicación solo se usa mientras grabas y el recorrido se queda en este iPhone.")
                HStack {
                    ForEach(RecorderKt.RECORD_SPORTS, id: \.self) { s in Chip(label: sportLabel(s), selected: sport == s) { sport = s } }
                }
                Button {
                    model.run {
                        try model.core.startRecording(sport: sport, time: now())
                        Recorder.shared.start(model.core)
                    }
                } label: { Text("Empezar a grabar").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
            } else {
                // El tiempo corre cada segundo; los puntos llegan del GPS aunque la pantalla se apague
                TimelineView(.periodic(from: .now, by: 1)) { _ in
                    if let view = model.core.recordingView(time: now()) { live(view) }
                }
                .onAppear { Recorder.shared.start(model.core) }  // la app se cerró a mitad: se sigue grabando
            }
        }
        .confirmationDialog("¿Descartar la grabación?", isPresented: $confirmDiscard, titleVisibility: .visible) {
            Button("Descartar", role: .destructive) {
                model.run("Grabación descartada") { model.core.discardRecording(); Recorder.shared.stop() }
            }
        } message: { Text("Se borra lo grabado hasta ahora.") }
        .sheet(isPresented: Binding(get: { opened != nil }, set: { if !$0 { opened = nil } })) {
            if let id = opened { ActivitySheet(id: id) }
        }
    }

    @ViewBuilder
    private func live(_ view: RecordingView) -> some View {
        VStack(alignment: .leading, spacing: Space.inCard) {
            Text(sportLabel(view.sport) + (view.paused ? " · en pausa" : "")).font(.ui(.headline, .bold))
            // En fila si caben enteras; si no (letra de accesibilidad), una debajo de otra: en fila se partían «Tiem / po» y
            // «0:0 / 0» (lámina grabar-pausa, CI 48318429318)
            ViewThatFits(in: .horizontal) {
                HStack {
                    figure("Tiempo", view.time)
                    Spacer()
                    figure("Distancia", view.distance)
                    Spacer()
                    figure(view.sport == "cycling" ? "Velocidad" : "Ritmo", view.pace)
                }
                VStack(alignment: .leading, spacing: Space.row) {
                    figure("Tiempo", view.time)
                    figure("Distancia", view.distance)
                    figure(view.sport == "cycling" ? "Velocidad" : "Ritmo", view.pace)
                }
            }
            if Recorder.shared.denied {
                Secondary("Brivel no tiene permiso de ubicación: actívalo en Ajustes → Privacidad → Localización para grabar el recorrido.", color: Palette.caution)
            } else if !view.hasSignal {
                Secondary("Buscando la señal del GPS: sal a cielo abierto. La distancia empieza a contar con el primer punto.")
            }
            // Terminar va en dos pasos, «Pausar» y después «Terminar y guardar»: un toque sudado ya no acaba la carrera, y nunca
            // con «Deshacer» (decisión 5 del director, R4 P-06). El núcleo no deja terminar en marcha
            if view.paused {
                FitRow(spacing: Space.inCard) {
                    Button { model.run { model.core.resumeRecording(time: now()) } } label: {
                        Text("Seguir").frame(maxWidth: .infinity)
                    }.buttonStyle(SecondaryStyle())
                    Button {
                        model.run("Actividad guardada") {
                            opened = try model.core.finishRecording()
                            Recorder.shared.stop()
                        }
                    } label: { Text(RecorderKt.FINISH_RECORDING).frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
                }
            } else {
                Button { model.run { model.core.pauseRecording(time: now()) } } label: {
                    Text("Pausar").frame(maxWidth: .infinity)
                }.buttonStyle(PrimaryStyle())
            }
            Button("Descartar la grabación") { confirmDiscard = true }.buttonStyle(TextActionStyle())
        }
    }

    private func figure(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading) {
            Text(label).font(.caption12).foregroundStyle(Palette.muted).fixedSize()
            Text(value).font(.mono(.title, .semibold)).fixedSize()
        }
    }
}

/// Perfil: zapatillas y bicis con sus kilómetros.
struct GearSection: View {
    @EnvironmentObject var model: AppModel
    @State private var editing: GearRow?
    @State private var adding = UserDefaults.standard.string(forKey: "sheet") == "new"  // `-sheet new`: el CI abre el formulario
    @State private var deleting: GearRow?

    var body: some View {
        let _ = model.version
        let screen = model.core.gear()
        Module {
            Button { adding = true } label: { Text("Añadir zapatillas o bici").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
            if let note = screen.garminNote { Source(text: note) }
            ForEach(screen.rows, id: \.id) { g in row(g, others: screen.rows.filter { $0.id != g.id && $0.sport == g.sport }) }
            Secondary(screen.rows.isEmpty ? TextsKt.EMPTY_GEAR : "Brivel suma los km de cada actividad al material en uso de ese deporte.")
        }
        .sheet(isPresented: $adding) { GearEditor(old: nil) }
        .sheet(isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } })) { GearEditor(old: editing) }
        .confirmationDialog("¿Borrar «\(deleting?.name ?? "")»?", isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }),
                            titleVisibility: .visible) {
            Button("Borrar", role: .destructive) {
                if let g = deleting { model.run("Material borrado") { model.core.deleteGear(id: g.id) } }
            }
        } message: { Text("Se borran también sus kilómetros apuntados.") }
    }

    private func state(_ g: GearRow) -> String { g.label + (g.retired ? " · retirado" : g.inUse ? " · en uso" : "") }

    @ViewBuilder
    private func row(_ g: GearRow, others: [GearRow]) -> some View {
        VStack(alignment: .leading, spacing: Space.tight) {
            HStack {
                VStack(alignment: .leading) {
                    Text(g.name).font(.ui(.body, .semibold, relativeTo: .subheadline))
                    Text(state(g)).font(.caption12).foregroundStyle(Palette.muted)
                }
                Spacer()
                Text(g.km).font(.mono(.body, .semibold))
            }
            Text(g.detail).font(.caption12).foregroundStyle(Palette.muted)
            if let warning = g.warning { Secondary(warning, color: Palette.caution) }
            // Pasar una de las últimas actividades a otro material del mismo deporte
            if !others.isEmpty {
                ForEach(g.uses, id: \.activity) { u in
                    HStack {
                        Text(u.text).font(.ui(.label))
                        Spacer()
                        Menu("Pasar a…") {
                            ForEach(others, id: \.id) { o in
                                Button(o.name) { model.run("Actividad cambiada de material") { try model.core.moveGearUse(activity: u.activity, gearId: o.id) } }
                            }
                        }.font(.ui(.label, .bold))
                    }
                }
            }
            HStack(spacing: Space.cards) {
                if !g.inUse { Button("Poner en uso") { model.run("\(g.name) está en uso") { model.core.useGear(id: g.id) } } }
                if !g.retired { Button("Retirar") { model.run("\(g.name) está retirado: conserva sus kilómetros") { model.core.retireGear(id: g.id) } } }
                Button("Cambiar") { editing = g }
                Button("Borrar") { deleting = g }
            }.buttonStyle(TextActionStyle())
        }
    }
}

private struct GearEditor: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let old: GearRow?
    @State private var name = ""
    @State private var sport = GearKt.GEAR_SPORTS.first ?? "running"
    @State private var since = Date()
    @State private var startKm = ""
    @State private var limitKm = ""
    @State private var error: String?
    @State private var original: [AnyHashable]?  // lo que había al abrir: si cambia, la hoja no se cierra sin preguntar
    @State private var asking = false

    private var draft: [AnyHashable] { [name, sport, since, startKm, limitKm] }
    private var changed: Bool { original.map { $0 != draft } ?? false }

    private static let day: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        f.locale = Locale(identifier: "en_US_POSIX")
        return f
    }()

    private func number(_ text: String) -> Double? { Double(text.replacingOccurrences(of: ",", with: ".")) }

    private func save() {
        let start = startKm.isEmpty ? 0 : number(startKm)
        let limit = limitKm.isEmpty ? nil : number(limitKm)
        guard let start, limitKm.isEmpty || limit != nil else { error = "Escribe los kilómetros con números"; return }
        do {
            try model.core.saveGear(id: old?.id, name: name, sport: sport, since: Self.day.string(from: since), startKm: start,
                                    limitKm: limit.map { KotlinDouble(double: $0) })
            model.run("Material guardado") {}
            dismiss()
        } catch { self.error = error.localizedDescription }  // dentro de la hoja: un aviso de abajo quedaría tapado
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.cards) {
                Text(old == nil ? "Añadir material" : "Cambiar material").font(.screenTitle)
                TextField("Nombre", text: $name).fieldBox()
                if old == nil {
                    ChipChoice(title: "Qué es", options: GearKt.GEAR_SPORTS.map { ($0, GearKt.GEAR_LABEL[$0] ?? $0) }, selection: $sport)
                }
                DatePicker("Cuenta las actividades desde", selection: $since, in: ...Date(), displayedComponents: .date)
                TextField("Kilómetros que ya llevaba", text: $startKm).keyboardType(.decimalPad).fieldBox()
                TextField("Avisar al pasar de (km, opcional)", text: $limitKm).keyboardType(.decimalPad).fieldBox()
                if let error { Secondary(error, color: Palette.caution) }
                Button { save() } label: { Text("Guardar").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
                Button { if changed { asking = true } else { dismiss() } } label: { Text("Cancelar").frame(maxWidth: .infinity) }.buttonStyle(SecondaryStyle())
            }.padding(Space.screenX)
        }
        .keyboardDone()
        .background(Palette.surface)
        .onAppear {
            guard original == nil else { return }
            if let old {
                name = old.name
                sport = old.sport
                since = Self.day.date(from: old.since) ?? Date()
                startKm = old.startKm > 0 ? oneDecimal(old.startKm) : ""
                limitKm = old.limitKm.map { oneDecimal($0.doubleValue) } ?? ""
            }
            original = draft
        }
        .keepsDraft(changed, asking: $asking) { dismiss() }
    }
}

private struct BadgeRow: View {
    let badge: BadgeView
    var body: some View {
        let earned = badge.earned != nil
        HStack(alignment: .top, spacing: Space.inCard) {
            Text("\(badge.points)").font(.ui(.body, .bold)).foregroundStyle(earned ? Palette.surface : Palette.muted)
                .frame(width: 40, height: 40)
                .background(Circle().fill(earned ? Palette.ok : Color.clear))
                .overlay(Circle().stroke(earned ? Palette.ok : Palette.muted, lineWidth: 2))
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: Space.tight) {
                Text(badge.title).font(.ui(.body, .semibold, relativeTo: .subheadline))
                Text(earned ? "\(badge.text) Ganada el \(badge.earned ?? "")." : badge.text).font(.caption12).foregroundStyle(Palette.muted)
                if !earned, let progress = badge.progress {
                    ProgressLine(fraction: badge.fraction)
                    Text(progress).font(.mono(.caption)).foregroundStyle(Palette.muted)
                }
            }
        }
    }
}

/// Progreso: nivel, puntos, medallas ganadas y las siguientes más cercanas.
struct BadgesSection: View {
    let badges: BadgesScreen
    @State private var shown: String? = nil

    var body: some View {
        let all = badges.earned + badges.next
        Module {
            HStack(spacing: Space.group) {
                Text("\(badges.level)").font(.ui(.headline, .bold)).foregroundStyle(Palette.surface).frame(width: 40, height: 40)
                    .background(Palette.ok).clipShape(Circle())
                VStack(alignment: .leading, spacing: Space.hair) {
                    Text("Nivel \(badges.level) · \(badges.points) \(badges.points == 1 ? "punto" : "puntos")").font(.ui(.headline, .bold))
                    if let next = badges.nextLevel { Secondary(next) }
                }
            }
            if let note = badges.garminNote { Source(text: note) }
            if let next = badges.next.first {
                Text("La más cerca").font(.section)
                BadgeRow(badge: next)
            }
            Text(badges.earned.isEmpty ? "Todas" : "Tienes \(badges.earned.count) de \(all.count)").font(.section)
            // Por filas: la explicación de la que se toca sale justo debajo de su fila, no al final de todas
            ForEach(Array(stride(from: 0, to: all.count, by: 3)), id: \.self) { i in
                let row = Array(all[i..<min(i + 3, all.count)])
                HStack(alignment: .top, spacing: Space.row) {
                    ForEach(row, id: \.id) { b in cell(b) }
                    ForEach(row.count..<3, id: \.self) { _ in Color.clear.frame(maxWidth: .infinity, maxHeight: 1) }
                }.fixedSize(horizontal: false, vertical: true)
                if let b = row.first(where: { $0.id == shown }) { BadgeRow(badge: b).padding(.vertical, Space.text) }
            }
        }
    }

    private func cell(_ b: BadgeView) -> some View {
        Button { withAnimation(Motion.short) { shown = shown == b.id ? nil : b.id } } label: {
            VStack(spacing: Space.text) {
                Text("\(b.points)").font(.ui(.label, .bold)).foregroundStyle(b.earned != nil ? Palette.surface : Palette.muted)
                    .frame(width: 34, height: 34).background(b.earned != nil ? Palette.ok : .clear).clipShape(Circle())
                    .overlay(Circle().stroke(b.earned != nil ? Palette.ok : Palette.muted, style: StrokeStyle(lineWidth: 2, dash: b.earned != nil ? [] : [4, 3])))
                Text(b.title).font(.ui(.caption, .semibold)).multilineTextAlignment(.center).foregroundStyle(Palette.text)
            }
            .padding(Space.text).frame(maxWidth: .infinity, minHeight: 84, maxHeight: .infinity).background(Palette.bg)
            .clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous).stroke(shown == b.id ? Palette.ok : .clear, lineWidth: 2))
        }.buttonStyle(RowStyle()).accessibilityAddTraits(shown == b.id ? .isSelected : [])
    }
}

/// Progreso: curvas de potencia y de ritmo de las actividades propias, como tabla.
struct CurvesSection: View {
    let curves: [Curve]
    var body: some View {
        ForEach(curves, id: \.title) { c in
            Module {
                Text(c.title).font(.section)
                Secondary("Tu mejor media en cada duración, con las actividades que has importado o grabado.")
                TableRow(cells: ["Duración", "Últimos 90 días", "Tu mejor"], header: true)
                ForEach(c.rows, id: \.duration) { r in TableRow(cells: [r.duration, r.recent, r.best]) }
                if let note = c.note { Secondary(note) }
            }
        }
    }
}
