import SwiftUI
import Shared

// Entrenar ahora o apuntarla después (núcleo: StrengthFlow.kt; aprobado por Gabriel el 2026-12-30), como StrengthFlow.kt
// de Android y web/src/StrengthFlow.tsx.

/// Los botones de la fuerza de un día. `card`: en la tarjeta de Hoy, un botón por fila y, a medias, cuánto falta.
/// `focus`: a dónde va VoiceOver cuando el botón pulsado desaparece.
struct StrengthActions: View {
    @EnvironmentObject var model: AppModel
    let date: String
    var card = false
    let focus: () -> Void
    @State private var after = false  // la lista de «Ya la he hecho»
    @State private var toSave: [DoneRow]?  // se guarda al cerrarse la hoja: guardar quita el botón que la abre

    var body: some View {
        let core = model.core
        let b = core.strengthButtons(date: date)
        VStack(alignment: .leading, spacing: Space.inCard) {
            if card, let half = b.half {
                TitleRow {
                    Text(StrengthFlowKt.STRENGTH_HALF_TITLE).font(.ui(.body, .bold))
                } trailing: {
                    Text(half.count).font(.mono(.caption, relativeTo: .caption)).foregroundStyle(Palette.muted)
                }
                ProgressLine(fraction: Double(half.done) / Double(max(half.sets, 1))).accessibilityHidden(true)
            }
            if let open = b.open {
                Button { model.strengthDate = date } label: { Text(card && b.half != nil ? "Seguir" : open).frame(maxWidth: .infinity) }
                    .buttonStyle(PrimaryStyle())
            }
            if b.half != nil {
                Button { model.run(focus: focus) { try core.finishTraining(date: date) } } label: { wide(StrengthFlowKt.STRENGTH_FINISH) }
                    .buttonStyle(SecondaryStyle())
                if card { Secondary(StrengthFlowKt.STRENGTH_HALF_NOTE) }
            }
            if let text = b.after {
                if b.open == nil {
                    Button { after = true } label: { Text(text).frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
                } else {
                    Button { after = true } label: { wide(text) }.buttonStyle(SecondaryStyle())
                }
            }
        }
        .sheet(isPresented: $after, onDismiss: {
            guard let rows = toSave else { return }
            toSave = nil
            model.run(focus: focus) { try core.saveStrengthDone(date: date, rows: rows) }
        }) { StrengthDoneSheet(plan: core.strengthDoneRows(date: date)) { toSave = $0 } }
    }

    private func wide(_ text: String) -> some View { Text(text).frame(maxWidth: .infinity) }
}

/// «¿Terminas aquí?»: con series por hacer, «Terminar» pregunta qué hacer con lo apuntado.
struct StrengthEndSheet: View {
    @Environment(\.dismiss) private var dismiss
    let text: String
    let finish: () -> Void
    let later: () -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.inCard) {
                Text(StrengthFlowKt.STRENGTH_END_TITLE).font(.ui(.cardTitle, .heavy, relativeTo: .title2)).accessibilityAddTraits(.isHeader)
                Secondary(text)
                Button { finish(); dismiss() } label: { Text(StrengthFlowKt.STRENGTH_END_SAVE).frame(maxWidth: .infinity) }.buttonStyle(PrimaryStyle())
                Button { later(); dismiss() } label: { Text(StrengthFlowKt.STRENGTH_END_LATER).frame(maxWidth: .infinity) }.buttonStyle(SecondaryStyle())
                Button { dismiss() } label: { Text(StrengthFlowKt.STRENGTH_END_BACK).frame(maxWidth: .infinity) }.buttonStyle(SecondaryStyle())
            }.padding(Space.screenX).padding(.top, Space.cards)
        }
        .background(Palette.surface)
        .presentationDetents([.medium, .large])
    }
}

/// «Ya la he hecho»: los ejercicios con lo que tocaba, para guardar tal cual o corregir. Sin cronómetro ni descansos.
private struct StrengthDoneSheet: View {
    @Environment(\.dismiss) private var dismiss
    let plan: [DoneRow]
    let save: ([DoneRow]) -> Void
    @State private var rows: [DoneRow]
    @State private var weights: [String]  // lo escrito: «42,» a medias aún no es un número
    @State private var open: Int?
    @State private var asking = false

    init(plan: [DoneRow], save: @escaping ([DoneRow]) -> Void) {
        self.plan = plan
        self.save = save
        _rows = State(initialValue: plan)
        _weights = State(initialValue: plan.map { r in r.weightKg.map { LiftsKt.kg(v: $0.doubleValue).replacingOccurrences(of: " kg", with: "") } ?? "" })
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.inCard) {
                    Text(StrengthFlowKt.STRENGTH_AFTER_TITLE).font(.ui(.cardTitle, .heavy, relativeTo: .title2)).accessibilityAddTraits(.isHeader)
                    Secondary(StrengthFlowKt.STRENGTH_AFTER_NOTE)
                    ForEach(Array(rows.enumerated()), id: \.element.exercise) { i, r in
                        Button { withAnimation(Motion.short) { open = open == i ? nil : i } } label: {
                            TitleRow {
                                Text(r.exercise).font(.ui(.body, .semibold)).multilineTextAlignment(.leading)
                            } trailing: {
                                HStack(spacing: Space.text) {
                                    Text(StrengthFlowKt.doneRowText(r: r)).font(.mono(.secondary)).foregroundStyle(Palette.muted)
                                    RowChevron(open: open == i)
                                }
                            }.frame(minHeight: 56)
                        }.buttonStyle(RowStyle()).accessibilityValue(open == i ? "abierto" : "cerrado")
                        if open == i {
                            FitRow(spacing: Space.inCard) {
                                field("Series", text: whole(Int(r.sets)) { change(i, sets: min(20, $0)) })
                                field(r.timed ? "Segundos" : "Repeticiones", text: whole(Int(r.reps)) { change(i, reps: $0) })
                                field("Peso (kg)", decimal: true, text: Binding(get: { weights[i] }, set: { t in
                                    weights[i] = String(t.filter { $0.isNumber || ".,".contains($0) }.prefix(6))
                                    let w = Double(weights[i].replacingOccurrences(of: ",", with: ".")).flatMap { $0 > 0 ? $0 : nil }
                                    rows[i] = DoneRow(exercise: r.exercise, sets: r.sets, weightKg: w.map { KotlinDouble(double: $0) }, reps: r.reps, timed: r.timed)
                                }))
                            }
                        }
                    }
                    Button { save(rows); dismiss() } label: {
                        Text(rows == plan ? StrengthFlowKt.STRENGTH_AFTER_SAVE : StrengthFlowKt.STRENGTH_AFTER_SAVE_EDITED).frame(maxWidth: .infinity)
                    }.buttonStyle(PrimaryStyle())
                }.padding(Space.screenX)
            }
            .background(Palette.surface)
            .keyboardDone()
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancelar") { if rows != plan { asking = true } else { dismiss() } } } }
        }
        .keepsDraft(rows != plan, asking: $asking) { dismiss() }
    }

    private func change(_ i: Int, sets: Int? = nil, reps: Int? = nil) {
        let r = rows[i]
        rows[i] = DoneRow(exercise: r.exercise, sets: sets.map(Int32.init) ?? r.sets, weightKg: r.weightKg, reps: reps.map(Int32.init) ?? r.reps, timed: r.timed)
    }

    private func whole(_ value: Int, _ set: @escaping (Int) -> Void) -> Binding<String> {
        Binding(get: { value == 0 ? "" : String(value) }, set: { set(Int(String($0.filter(\.isNumber).prefix(3))) ?? 0) })
    }

    private func field(_ label: String, decimal: Bool = false, text: Binding<String>) -> some View {
        VStack(alignment: .leading, spacing: Space.hair) {
            Secondary(label)
            TextField("—", text: text).keyboardType(decimal ? .decimalPad : .numberPad).textFieldStyle(.roundedBorder).accessibilityLabel(label)
        }.frame(minWidth: 88)
    }
}
