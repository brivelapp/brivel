import SwiftUI
import Shared

// Biblioteca de ejercicios (Library.kt del núcleo), como Library.kt de Android y web/src/Library.tsx

private struct ExerciseRow: View {
    let card: ExerciseCard
    let detail: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: Space.group) {
                ExerciseFigure(name: card.name, size: 40).frame(width: 44, height: 44)
                    .background(Palette.band).clipShape(RoundedRectangle(cornerRadius: Radius.badge, style: .continuous))
                VStack(alignment: .leading, spacing: Space.hair) {
                    Text(card.name).font(.ui(.body, .bold)).multilineTextAlignment(.leading)
                    Secondary(detail)
                }
                Spacer()
                RowChevron()
            }.contentShape(Rectangle())
        }.buttonStyle(RowStyle())
    }
}

/// La ficha: patrón, material y claves de técnica. Si ya lo has hecho, tu historial va delante y la técnica se pliega
/// (R3b C6). Con `onSwap`, en lugar del historial, por cuáles se puede cambiar (mismo patrón) y, si ya es un cambio
/// (`original`), volver al del plan.
struct ExerciseSheet: View {
    @EnvironmentObject var model: AppModel
    let name: String
    let original: String?
    let onSwap: ((String) -> Void)?
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            ScrollView {
                if let card = model.core.exerciseCard(name: name) {
                    let history = onSwap == nil ? model.core.exerciseHistory(name: name) : nil
                    let done = history.map { !$0.days.isEmpty } ?? false
                    VStack(alignment: .leading, spacing: Space.group) {
                        HStack(spacing: Space.group) {
                            ExerciseFigure(name: card.name, size: 56).frame(width: 64, height: 64)
                                .background(Palette.band).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
                            Secondary([card.patternLabel, card.equipment.joined(separator: ", "), card.timed ? "por tiempo" : "por repeticiones"].filter { !$0.isEmpty }.joined(separator: " · "))
                        }
                        if let history, done { ExerciseHistoryRows(history: history) }
                        if done {
                            Fold(title: "Cómo se hace", line: card.muscles.isEmpty ? nil : card.zone()) { technique(card) }
                        } else {
                            technique(card)
                        }
                        if history != nil && !done {
                            Text("Tu historial").font(.section).accessibilityAddTraits(.isHeader)
                            Secondary(TrainingKt.HISTORY_EMPTY)
                        }
                        if let onSwap {
                            Text("Cambiar por").font(.section)
                            if let original {
                                Button("Volver a \(original)") { onSwap(original); dismiss() }.buttonStyle(SecondaryStyle())
                            }
                            ForEach(model.core.swapOptions(name: original ?? name).filter { $0.name != name }, id: \.name) { o in
                                ExerciseRow(card: o, detail: o.equipment.joined(separator: ", ")) { onSwap(o.name); dismiss() }
                            }
                            Secondary("El cambio vale desde esta sesión; las anteriores siguen con el que hiciste.")
                        }
                    }.padding(Space.screenX)
                }
            }
            .background(Palette.bg)
            .navigationTitle(name).navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Cerrar") { dismiss() } } }
        }
    }

    /// Cómo se hace: zona, músculos, descripción y claves de técnica, con su fuente.
    @ViewBuilder private func technique(_ card: ExerciseCard) -> some View {
        ExerciseFigureFull(name: card.name)
        if !card.muscles.isEmpty { Secondary("Zona: \(card.zone()) · Músculos: \(card.muscles.joined(separator: ", "))") }
        if !card.description_.isEmpty { Text(card.description_).font(.small) }  // `description` a secas es el volcado de Kotlin
        ForEach(card.cues, id: \.self) { Text("• \($0)").font(.small) }
        Source(text: card.cueSource)
    }
}

/// Lo que has hecho en ese ejercicio: la gráfica (1RM estimado o mejor serie), tus marcas y los últimos días.
private struct ExerciseHistoryRows: View {
    let history: ExerciseHistory

    private func line(_ title: String, _ detail: String?, _ value: String) -> some View {
        HStack(spacing: Space.inCard) {
            VStack(alignment: .leading, spacing: Space.hair) {
                Text(title).font(.body15)
                if let detail { Source(text: detail) }
            }
            Spacer()
            Text(value).font(.mono(.body, .semibold)).fixedSize()
        }
    }

    var body: some View {
        Text("Tu historial").font(.section).accessibilityAddTraits(.isHeader)
        if let chart = history.chart {
            line(chart.label, nil, chart.valueText)
            if chart.points.count > 1 {
                // Con nombre, cifras y fechas: la misma línea era muda y sin ejes (R7 P3 y P4)
                let view = ChartsKt.chartView(m: chart, days: 0)
                Sparkline(values: chart.points.map { $0.value }, low: nil, high: nil, color: Palette.ok, label: view.summary).frame(height: 56)
                HStack {
                    Text(view.fromLabel)
                    Spacer()
                    Text(view.toLabel)
                }.font(.mono(.caption, relativeTo: .caption)).foregroundStyle(Palette.muted)
            }
            Source(text: chart.explanation)
        }
        ForEach(history.records, id: \.title) { r in line(r.title, r.date.map { ScreensKt.dateLabel(date: $0) }, r.value) }
        Secondary("Últimos días")
        ForEach(history.days, id: \.date) { d in
            line(ScreensKt.dateLabel(date: d.date), FormatsKt.seriesText(n: d.sets) + (d.volumeKg > 0 ? " · \(Int(d.volumeKg.rounded())) kg movidos" : ""), d.best)
        }
    }
}

/// Elegir un ejercicio de la biblioteca, buscando por nombre: para añadirlo al entreno libre.
struct ExercisePicker: View {
    @EnvironmentObject var model: AppModel
    let choose: (String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""
    @State private var mine = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.inCard) {
                    TextField("Buscar", text: $query).textFieldStyle(.roundedBorder)
                    if !model.core.equipment.isEmpty { Toggle("Solo con mi material", isOn: $mine).font(.small) }
                    let found = model.core.libraryByZone(query: query, zone: nil, equipment: nil, mine: mine)
                    Secondary("\(found.count) ejercicios" + (found.count > 40 ? ": escribe para acotar (se ven 40)" : ""))
                    ForEach(Array(found.prefix(40)), id: \.name) { c in
                        ExerciseRow(card: c, detail: c.patternLabel) { choose(c.name); dismiss() }
                    }
                }.padding(Space.screenX)
            }
            .background(Palette.bg)
            .navigationTitle("Añadir ejercicio").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { dismiss() } } }  // sin formulario: solo se busca y se elige
        }
    }
}

/// En Entrenar: todos los ejercicios, con búsqueda y filtros de zona y de material, y el material que tienes.
struct LibrarySection: View {
    @EnvironmentObject var model: AppModel
    @State private var query = ""
    @State private var zone: String?
    @State private var equipment: String?
    @State private var mine = false
    @State private var limit = 60
    @State private var shown: String? = LibrarySection.launchCard()  // como `adding`/`editing`: un `.sheet` puesto desde `.onAppear` se pierde si la vista aún no está en pantalla
    @State private var creating: String?  // «Nuevo ejercicio «…»» desde una búsqueda sin resultados, con ese nombre
    private static var autoShown = false  // `-sheet exercise`: la ficha del último ejercicio hecho, una vez, para el CI
    private static var autoCard = false  // se gasta al cerrar la ficha: el `init` de una vista puede correr varias veces antes de que se quede una

    /// `-card "Nombre"`: la ficha de ese ejercicio por su nombre, la primera vez, para el CI. Escribe en consola lo que leyó
    /// (`BRIVEL-CI card=…`) para ver en el registro del simulador si el argumento llegó.
    static func launchCard() -> String? {
        let raw = UserDefaults.standard.string(forKey: "card")
        guard let raw, !autoCard else { return nil }
        NSLog("BRIVEL-CI card=\"%@\"", raw)
        return raw
    }

    /// Cápsulas en una fila que se desliza (zona y material): sin los dos menús desplegables de antes.
    private func strip(_ options: [(String?, String)], _ selected: String?, _ pick: @escaping (String?) -> Void) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: Space.row) {
                ForEach(Array(options.enumerated()), id: \.offset) { _, o in Chip(label: o.1, selected: selected == o.0) { pick(o.0) } }
            }
        }
    }

    var body: some View {
        let _ = model.version
        let owned = model.core.equipment
        let q = query.trimmingCharacters(in: .whitespaces)
        // Sin buscar ni filtrar, lo que ya has hecho arriba, a un toque: su ficha abre con tu historial delante (R3b C6)
        let mineFirst = q.isEmpty && zone == nil && equipment == nil && !mine ? Array(model.core.myExercises().prefix(5)) : []
        let list = model.core.libraryByZone(query: query, zone: zone, equipment: equipment, mine: mine)
        VStack(alignment: .leading, spacing: Space.cards) {
            Module {
                TextField("Buscar", text: $query).textFieldStyle(.roundedBorder)
                strip([(nil, "Todas")] + LibraryKt.ZONES.map { ($0, $0) }, zone) { zone = $0 }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: Space.row) {
                        if !owned.isEmpty { Chip(label: "Mi material", selected: mine) { mine.toggle() } }
                        ForEach(LibraryKt.EQUIPMENT, id: \.self) { t in Chip(label: t, selected: equipment == t) { equipment = equipment == t ? nil : t } }
                    }
                }
            }
            // Lo que tienes, arriba: el plan solo te propone variantes que puedas hacer con ello (el peso corporal siempre cuenta)
            Fold(title: "Tu material", line: owned.isEmpty ? "Solo tu peso" : owned.joined(separator: ", ")) {
                Module {
                    Flow(spacing: Space.row) {
                        ForEach(LibraryKt.EQUIPMENT.filter { $0 != "peso corporal" }, id: \.self) { tag in
                            Chip(label: tag, selected: owned.contains(tag)) {
                                model.run { try model.core.setEquipment(tags: owned.contains(tag) ? owned.filter { $0 != tag } : owned + [tag]) }
                            }
                        }
                    }
                }
            }
            if !mineFirst.isEmpty {
                Text("Tus ejercicios").font(.section).accessibilityAddTraits(.isHeader)
                ForEach(mineFirst, id: \.name) { m in
                    RowButton(title: m.name, value: "última vez: \(ScreensKt.dateLabel(date: m.last).lowercased())") { shown = m.name }
                }
                Text("Todos").font(.section).accessibilityAddTraits(.isHeader)
            }
            if list.isEmpty && !q.isEmpty {
                Callout(title: "Ningún ejercicio con «\(q)»", text: "Si lo haces y no está en la biblioteca, créalo: luego lo añades a tus rutinas y entrenos.",
                        action: "Nuevo ejercicio «\(q)»") { creating = q }
            }
            Module {
                Secondary("\(list.count) ejercicios")
                    .onChange(of: list.count) { _, n in model.announce("\(n) ejercicios") }  // al buscar o filtrar (R9)
                ForEach(Array(list.prefix(limit)), id: \.name) { c in ExerciseRow(card: c, detail: c.patternLabel) { shown = c.name } }
                if list.count > limit { Button("Ver más") { limit += 60 }.buttonStyle(SecondaryStyle()) }
            }
        }
        .onAppear {
            guard UserDefaults.standard.string(forKey: "sheet") == "exercise", !Self.autoShown else { return }
            Self.autoShown = true
            shown = model.core.myExercises().first?.name
        }
        .onChange(of: query) { _, _ in limit = 60 }
        .onChange(of: zone) { _, _ in limit = 60 }
        .onChange(of: equipment) { _, _ in limit = 60 }
        .onChange(of: mine) { _, _ in limit = 60 }
        // Una sola hoja para las dos cosas: con dos `.sheet` encadenados en la misma vista, el primero (la ficha) no llegaba
        // a abrirse nunca, ni al tocar una fila ni con `-card` o `-sheet exercise` en las capturas del CI (2026-12-23).
        // Nunca se piden las dos a la vez: «Nuevo ejercicio» sale de una búsqueda sin resultados, la ficha de una fila
        .sheet(isPresented: Binding(get: { shown != nil || creating != nil }, set: { if !$0 { shown = nil; creating = nil; Self.autoCard = true } })) {
            if let creating { NewExercise(name: creating) } else if let shown { ExerciseSheet(name: shown, original: nil, onSwap: nil) }
        }
    }
}
