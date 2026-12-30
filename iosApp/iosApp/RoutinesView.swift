import SwiftUI
import Shared

// Rutinas propias (Routines.kt del núcleo), como Routines.kt de Android y web/src/Routines.tsx: esos días sustituyen a
// la fuerza del plan

private let days: [(String, String)] = [("MON", "L"), ("TUE", "M"), ("WED", "X"), ("THU", "J"), ("FRI", "V"), ("SAT", "S"), ("SUN", "D")]

private func daysText(_ selected: [String]) -> String {
    selected.isEmpty ? "sin días: no entra en el plan"
        : days.filter { selected.contains($0.0) }.map { (TextsKt.WEEKDAY_LABEL[$0.0] ?? $0.0).lowercased() }.joined(separator: ", ")
}

private struct DraftExercise: Identifiable, Hashable {
    let id = UUID()
    var name: String
    var sets: Int
    var low: Int
    var high: Int
    var linked = false  // en superserie con el anterior
}

/// Un número de 1 a 3 cifras: vacío es 0 (el núcleo lo rechaza al guardar).
private struct NumberField: View {
    let label: String
    @Binding var value: Int
    var body: some View {
        VStack(alignment: .leading, spacing: Space.hair) {
            Secondary(label)
            TextField(label, text: Binding(get: { value == 0 ? "" : String(value) },
                                           set: { value = Int(String($0.filter(\.isNumber).prefix(3))) ?? 0 }))
                .keyboardType(.numberPad).textFieldStyle(.roundedBorder)
        }
    }
}

/// El editor de rutina, modal a pantalla completa (decisión 6 del director; R3b C3 con lo que pidieron las críticas):
/// «Cancelar» y «Guardar» arriba y siempre a la vista; lo escrito se guarda en el núcleo a cada cambio, así que cerrar la
/// app no lo pierde (Rutinas enseña el borrador); con cambios, «Cancelar», deslizar y el escape de VoiceOver preguntan;
/// «Añadir ejercicios» elige varios a la vez; y los días avisan antes de quitárselos a otra rutina. `id`: "" la nueva.
struct RoutineEditor: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let id: String
    @State private var start: Routine?  // con lo que empezó (routineToEdit: su borrador o la guardada); nil hasta abrir
    @State private var name = ""
    @State private var selected: [String] = []
    @State private var exercises: [DraftExercise] = []
    @State private var rir = 2
    @State private var saveError: String?
    @State private var confirmDelete = false
    @State private var asking = false

    private var draft: [AnyHashable] { [name, selected, exercises, rir] }
    private var routine: Routine {
        Routine(id: id, name: name,
                exercises: exercises.map { RoutineExercise(name: $0.name, sets: Int32(clamping: $0.sets), low: Int32(clamping: $0.low), high: Int32(clamping: $0.high), linked: $0.linked) },
                days: selected, rir: Int32(clamping: rir), since: start?.since ?? "")
    }
    /// Distinto de lo guardado: es un borrador, y cerrar sin guardar pregunta (lo mismo que mira el núcleo en saveRoutineDraft).
    private var changed: Bool {
        start != nil && routine != (id.isEmpty ? RoutinesKt.NEW_ROUTINE : model.core.routines.first { $0.id == id })
    }
    private func timed(_ name: String) -> Bool { model.core.exerciseCard(name: name)?.timed ?? false }

    var body: some View {
        let notes = start == nil ? [] : model.core.routineDayNotes(draft: routine)
        NavigationStack {
            ScrollViewReader { scroll in
                ScrollView {
                    VStack(alignment: .leading, spacing: Space.cards) {
                        // El error, arriba y a la vista: «Guardar» también está arriba
                        if let saveError { Secondary(saveError, color: Palette.caution).id("error") }
                        TextField("Nombre", text: $name).textFieldStyle(.roundedBorder)
                        Text("Qué días la haces").font(.section).accessibilityAddTraits(.isHeader)
                        Flow(spacing: Space.text) {  // con letra de accesibilidad, los 7 días no caben y se cortaban («N», «[»)
                            ForEach(days, id: \.0) { key, label in
                                Chip(label: label, selected: selected.contains(key)) {
                                    // En el orden de la semana: quitar y volver a poner un día no deja un borrador sin cambios
                                    selected = days.map(\.0).filter { $0 == key ? !selected.contains(key) : selected.contains($0) }
                                }.accessibilityLabel(TextsKt.WEEKDAY_LABEL[key] ?? key)
                            }
                        }
                        // Antes de guardar, qué rutina pierde ese día (UX-R03b-006)
                        ForEach(notes, id: \.self) { Secondary($0, color: Palette.caution) }
                        Secondary("Esos días sustituye a la fuerza de tu plan. Un día solo puede tener una rutina.")
                        Text("Ejercicios").font(.section).accessibilityAddTraits(.isHeader)
                        if exercises.isEmpty { Secondary("Añade los ejercicios: puedes elegir varios a la vez.") }
                        ForEach($exercises) { $e in
                            Module {
                                HStack {
                                    Text(e.name).font(.ui(.body, .bold))
                                    Spacer()
                                    Button("Quitar") { exercises.removeAll { $0.id == e.id } }.buttonStyle(TextActionStyle())
                                        .accessibilityLabel("Quitar \(e.name)")
                                }
                                let unit = timed(e.name) ? "s" : "reps"
                                HStack(spacing: Space.row) {
                                    NumberField(label: "Series", value: $e.sets)
                                    NumberField(label: "Desde (\(unit))", value: $e.low)
                                    NumberField(label: "Hasta (\(unit))", value: $e.high)
                                }
                                if exercises.first?.id != e.id { Toggle("En superserie con el anterior", isOn: $e.linked).font(.small) }
                            }
                        }
                        // Una página apilada en el modal, con su buscador: elegir varios y «Añadir N»
                        NavigationLink { ExercisePick(have: exercises.map(\.name)) { add($0) } } label: { Text("Añadir ejercicios") }
                            .buttonStyle(SecondaryStyle())
                        ChipChoice(title: "Reserva al acabar cada serie", options: (0...5).map { ($0, $0 == 0 ? "Hasta no poder más" : "\($0)") }, selection: $rir)
                        Secondary("Brivel te propone el peso con lo que apuntes, sin subir nunca más de un 10 % de una vez.")
                        if !id.isEmpty { Button("Borrar rutina", role: .destructive) { confirmDelete = true }.buttonStyle(TextActionStyle()) }
                    }.padding(Space.screenX)
                }
                .onChange(of: saveError) { _, error in if error != nil { withAnimation(Motion.medium) { scroll.scrollTo("error", anchor: .top) } } }
            }
            .keyboardDone()
            .background(Palette.bg)
            .navigationTitle(id.isEmpty ? "Nueva rutina" : "Editar rutina").navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { if changed { asking = true } else { dismiss() } } }
                ToolbarItem(placement: .confirmationAction) { Button("Guardar") { save() } }
            }
            .onAppear {
                guard start == nil else { return }
                do {
                    let r = try model.core.routineToEdit(id: id)
                    name = r.name
                    selected = r.days
                    exercises = r.exercises.map { DraftExercise(name: $0.name, sets: Int($0.sets), low: Int($0.low), high: Int($0.high), linked: $0.linked) }
                    rir = Int(r.rir)
                    start = r
                } catch {
                    model.show(error.localizedDescription)  // «Esa rutina ya no existe» (borrada en otro dispositivo)
                    DispatchQueue.main.async { dismiss() }  // tras subir la hoja: cerrarla mientras sube no siempre la cierra
                }
            }
            // Lo escrito, al núcleo a cada cambio: cerrar la app no lo pierde (decisión 6)
            .onChange(of: draft) { _, _ in if start != nil { model.core.saveRoutineDraft(draft: routine) } }
            .onChange(of: notes) { _, now in if !now.isEmpty { model.announce(now.joined(separator: " ")) } }
            .confirmationDialog("¿Borrar la rutina «\(name)»?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Borrar", role: .destructive) {
                    model.run("Rutina borrada") { model.core.deleteRoutine(id: id) }
                    dismiss()
                }
            }
        }
        .presentationDetents([.large])
        .keepsDraft(changed, asking: $asking) {
            model.core.discardRoutineDraft(id: id)
            model.refresh()
            dismiss()
        }
    }

    private func add(_ names: [String]) {
        exercises += names.filter { n in !exercises.contains { $0.name == n } }
            .map { timed($0) ? DraftExercise(name: $0, sets: 3, low: 20, high: 40) : DraftExercise(name: $0, sets: 3, low: 8, high: 12) }
    }

    private func save() {
        // El aviso general no se ve bien con la hoja abierta: el error se enseña arriba, dentro de ella, y se anuncia
        do { _ = try model.core.saveRoutine(routine: routine) } catch {
            saveError = error.localizedDescription
            model.announce(error.localizedDescription)
            return
        }
        model.run("Rutina guardada") {}
        dismiss()
    }
}

/// «Añadir ejercicios» del editor: buscar, marcar varios y «Añadir N» (R3b C3). Los que ya tiene la rutina no salen.
private struct ExercisePick: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    let have: [String]
    let add: ([String]) -> Void
    @State private var query = ""
    @State private var picked: [String] = []
    @State private var found: [ExerciseCard] = []  // una vez por búsqueda: marcar no la recalcula (crítica de R10w en la web)

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.inCard) {
                Secondary("\(found.count) ejercicios" + (found.count > 40 ? ": escribe para acotar (se ven 40)" : ""))
                CheckList(options: found.prefix(40).map { ($0.name, $0.name, Optional($0.patternLabel)) }, selected: picked) { name in
                    if picked.contains(name) { picked.removeAll { $0 == name } } else { picked.append(name) }
                    model.announce(picked.count == 1 ? "1 marcado" : "\(picked.count) marcados")
                }
            }.padding(Space.screenX)
        }
        .keyboardDone()
        .background(Palette.bg)
        .searchable(text: $query, prompt: "Buscar")
        .onChange(of: query, initial: true) { _, q in
            found = model.core.libraryByZone(query: q, zone: nil, equipment: nil, mine: false).filter { !have.contains($0.name) }
        }
        .navigationTitle("Añadir ejercicios").navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .confirmationAction) {
                Button(picked.isEmpty ? "Añadir" : "Añadir \(picked.count)") { add(picked); dismiss() }.disabled(picked.isEmpty)
            }
        }
    }
}

/// Un ejercicio propio; desde la Biblioteca sin resultados, con lo buscado como nombre (R3b C6).
struct NewExercise: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var name: String
    @State private var pattern = "sentadilla"
    @State private var timed = false
    @State private var saveError: String?
    @State private var original: [AnyHashable]?  // lo que había al abrir: si cambia, la hoja no se cierra sin preguntar
    @State private var asking = false

    init(name: String = "") { _name = State(initialValue: name) }

    private var draft: [AnyHashable] { [name, pattern, timed] }
    private var changed: Bool { original.map { $0 != draft } ?? false }

    var body: some View {
        NavigationStack {
            VStack(alignment: .leading, spacing: Space.cards) {
                TextField("Nombre", text: $name).textFieldStyle(.roundedBorder)
                Picker("Tipo", selection: $pattern) {
                    ForEach(LibraryKt.PATTERN_LABEL.sorted { $0.value < $1.value }, id: \.key) { Text($0.value).tag($0.key) }
                }
                Toggle("Va por tiempo, no por repeticiones", isOn: $timed)
                if let saveError { Text(saveError).foregroundStyle(Palette.danger) }
                Button("Guardar") { save() }.buttonStyle(PrimaryStyle())
                Spacer()
            }
            .padding(Space.screenX).background(Palette.bg)
            .navigationTitle("Nuevo ejercicio").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { if changed { asking = true } else { dismiss() } } } }
            .onAppear { if original == nil { original = draft } }
        }
        .keepsDraft(changed, asking: $asking) { dismiss() }
    }

    private func save() {
        do { _ = try model.core.saveCustomExercise(exercise: CustomExercise(name: name, pattern: pattern, timed: timed)) } catch { saveError = error.localizedDescription; return }
        model.run("Ejercicio guardado") {}
        dismiss()
    }
}

/// En Entrenar: las rutinas propias, sus borradores y el botón para crear otra.
struct RoutinesSection: View {
    @EnvironmentObject var model: AppModel
    @State private var editing: String? = UserDefaults.standard.string(forKey: "sheet") == "new" ? "" : nil  // `-sheet new`: el CI abre el editor
    @State private var adding = false

    private func count(_ n: Int) -> String { n == 1 ? "1 ejercicio" : "\(n) ejercicios" }

    private func row(_ title: String, _ detail: String, _ open: @escaping () -> Void) -> some View {
        Button(action: open) {
            HStack {
                VStack(alignment: .leading, spacing: Space.hair) {
                    Text(title).font(.ui(.body, .bold))
                    Secondary(detail)
                }
                Spacer()
                RowChevron()
            }.contentShape(Rectangle())
        }.buttonStyle(RowStyle())
    }

    var body: some View {
        let routines = model.core.routines
        let drafts = model.core.routineDraftList
        let draftNew = drafts.first { $0.id.isEmpty }
        Module {
            Button { editing = "" } label: { Text("Nueva rutina").frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
            // Lo escrito y sin guardar se ve y se retoma (R2 sobre R3b C3)
            if let draftNew {
                row(draftNew.name.trimmingCharacters(in: .whitespaces).isEmpty ? "Rutina nueva" : draftNew.name, "Borrador sin guardar") { editing = "" }
            }
            if routines.isEmpty && draftNew == nil { Secondary(TextsKt.EMPTY_ROUTINES) }
            ForEach(routines, id: \.id) { r in
                row(r.name, "\(count(r.exercises.count)) · \(daysText(r.days))" + (drafts.contains { $0.id == r.id } ? " · cambios sin guardar" : "")) {
                    editing = r.id
                }
            }
            Text("Ejercicios propios").font(.section)
            if model.core.customExercises.isEmpty { Secondary("Si falta alguno en la biblioteca, créalo aquí.") }
            ForEach(model.core.customExercises, id: \.name) { e in
                HStack {
                    Text(e.name)
                    Spacer()
                    Button("Borrar") { model.run("Ejercicio borrado") { try model.core.deleteCustomExercise(name: e.name) } }.buttonStyle(TextActionStyle())
                }
            }
            Button { adding = true } label: { Text("Nuevo ejercicio").frame(maxWidth: .infinity) }.buttonStyle(SecondaryStyle())
        }
        .sheet(isPresented: $adding) { NewExercise() }
        .sheet(isPresented: Binding(get: { editing != nil }, set: { if !$0 { editing = nil } })) {
            if let editing { RoutineEditor(id: editing) }
        }
    }
}
