import SwiftUI
import Shared

// Hoy a gusto de cada uno (decidido el 2026-11-23), como Widgets.tsx y TodayWidgets.kt: debajo de la sesión, widgets
// medios (dos por fila) o anchos. Mantener pulsado (menú contextual del sistema) o «⋯» abren el menú: Medio, Ancho y
// Quitar de Hoy (opción B). «Editar» (cabecera de Hoy, d2) abre «Editar Hoy»: una columna, cada widget se arrastra o se
// sube y baja con botones, con su tamaño dibujado y «Quitar de Hoy». «Añadir a Hoy» enseña los dos tamaños antes (opción C).
// Tocar su título abre su sitio (R3a P2, R4 P-11: el gesto es un atajo, nunca el único camino). El orden es de este iPhone.

struct TodayWidgets: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dynamicTypeSize) private var typeSize
    let screen: TodayScreen
    @Binding var editing: Bool  // «Editar Hoy»: lo abre la cabecera de TodayView
    @State private var adding = false
    // Tras «Quitar de Hoy», el widget siguiente o «Añadir a Hoy» (R4 P-08); TodayView lo usa al cerrar «¿Tienes reloj?»
    let focus: AccessibilityFocusState<String?>.Binding

    /// Filas: un ancho solo; dos medios seguidos, juntos. Con texto de accesibilidad, cada uno a lo ancho.
    private func rows(_ widgets: [WidgetView]) -> [[WidgetView]] {
        var rows: [[WidgetView]] = []
        var i = 0
        while i < widgets.count {
            let w = widgets[i]
            if !editing, !w.wide && !typeSize.isAccessibilitySize, i + 1 < widgets.count, !widgets[i + 1].wide {
                rows.append([w, widgets[i + 1]]); i += 2
            } else {
                rows.append([w]); i += 1
            }
        }
        return rows
    }

    var body: some View {
        let _ = model.version
        let widgets = model.core.todayWidgets()
        VStack(alignment: .leading, spacing: Space.group) {
            HStack {
                Spacer()
                Button("Añadir a Hoy") { adding = true }.buttonStyle(TextActionStyle()).accessibilityFocused(focus, equals: "")
            }
            if widgets.isEmpty { Secondary("Sin widgets. Con «Añadir a Hoy» pones los que quieras.") }
            ForEach(Array(rows(widgets).enumerated()), id: \.offset) { _, row in
                HStack(alignment: .top, spacing: Space.group) {
                    ForEach(row, id: \.key) { w in
                        let index = widgets.firstIndex { $0.key == w.key } ?? 0
                        WidgetCard(widget: w, index: index, count: widgets.count, screen: screen, editing: editing,
                                   focus: focus, next: index + 1 < widgets.count ? widgets[index + 1].key : "")
                    }
                    // Un medio solo ocupa media fila, como en Android y la web
                    if row.count == 1, !editing, !row[0].wide, !typeSize.isAccessibilitySize { Color.clear.frame(maxWidth: .infinity, maxHeight: 1) }
                }
            }
        }
        .sheet(isPresented: $adding) { AddWidgetSheet() }
    }
}

private struct WidgetCard: View {
    @EnvironmentObject var model: AppModel
    let widget: WidgetView
    let index: Int
    let count: Int
    let screen: TodayScreen
    let editing: Bool
    let focus: AccessibilityFocusState<String?>.Binding
    let next: String  // el widget de después; "" es «Añadir a Hoy»

    @ViewBuilder private var menuItems: some View {
        Button { model.run { model.core.setWidgetWide(key: widget.key, wide: false) } } label: {
            Label("Medio", systemImage: widget.wide ? "square" : "checkmark.square")
                .accessibilityAddTraits(widget.wide ? [] : .isSelected)
        }
        Button { model.run { model.core.setWidgetWide(key: widget.key, wide: true) } } label: {
            Label("Ancho", systemImage: widget.wide ? "checkmark.rectangle" : "rectangle")
                .accessibilityAddTraits(widget.wide ? .isSelected : [])
        }
        Button(role: .destructive) { remove() } label: { Label(WidgetsKt.WIDGET_REMOVE, systemImage: "minus.circle") }
    }

    private func remove() { model.run(focus: { focus.wrappedValue = next }) { model.core.removeWidget(key: widget.key) } }

    /// Lo pone en `to` y lo anuncia («Sueño, ahora 2.º de 4»); el texto se pide antes, porque el núcleo lo calcula sin moverlo.
    private func move(to: Int) {
        let said = model.core.widgetPositionAnnouncement(key: widget.key, to: Int32(clamping: to))
        let moved = model.run { model.core.moveWidget(key: widget.key, to: Int32(clamping: to)) }
        if moved { model.announce(said) }
    }

    private func sizeButton(wide: Bool) -> some View {
        let on = widget.wide == wide
        return Button { model.run { model.core.setWidgetWide(key: widget.key, wide: wide) } } label: {
            // El tamaño dibujado, sin escribir «Medio» ni «Ancho» (decisión del 2026-11-23): media o toda la fila
            RoundedRectangle(cornerRadius: Radius.mark, style: .continuous).fill(on ? Palette.text : Palette.muted)
                .frame(width: wide ? 24 : 12, height: 16).frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
        }
        .buttonStyle(RowStyle()).accessibilityLabel(wide ? "Ancho" : "Medio").accessibilityAddTraits(on ? .isSelected : [])
    }

    private var editControls: some View {
        HStack(spacing: Space.tight) {
            Button { move(to: index - 1) } label: { Glyph(name: "arrow_up", size: 22).frame(minWidth: 44, minHeight: 44).contentShape(Rectangle()) }
                .buttonStyle(RowStyle()).disabled(index == 0).opacity(index == 0 ? 0.35 : 1).accessibilityLabel("Subir \(widget.title)")
            Button { move(to: index + 1) } label: { Glyph(name: "arrow_down", size: 22).frame(minWidth: 44, minHeight: 44).contentShape(Rectangle()) }
                .buttonStyle(RowStyle()).disabled(index == count - 1).opacity(index == count - 1 ? 0.35 : 1).accessibilityLabel("Bajar \(widget.title)")
            sizeButton(wide: false)
            sizeButton(wide: true)
            Spacer(minLength: 0)
            Button { remove() } label: {
                Glyph(name: "minus", size: 22).frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
            }
            .buttonStyle(RowStyle()).accessibilityLabel("\(WidgetsKt.WIDGET_REMOVE): \(widget.title)")
        }
    }

    private func move(key: String, to: Int) {
        let said = model.core.widgetPositionAnnouncement(key: key, to: Int32(clamping: to))
        let moved = model.run { model.core.moveWidget(key: key, to: Int32(clamping: to)) }
        if moved { model.announce(said) }
    }

    var body: some View {
        Module {
            HStack {
                // Solo el título es el botón, con su chevron: la tarjeta no puede serlo, porque un Button dentro de otro se
                // traga los toques («⋯» va dentro; crítica de R10i). Mantener pulsado abre el menú y no navega al soltar
                if let target = widget.target, !editing {
                    Button { model.open(target) } label: {
                        HStack(spacing: Space.tight) { Text(widget.title).font(.section).multilineTextAlignment(.leading); RowChevron() }
                            .frame(minHeight: 44).contentShape(Rectangle())
                    }
                    .buttonStyle(RowStyle()).frame(maxWidth: .infinity, alignment: .leading)
                } else {
                    Text(widget.title).font(.section).frame(maxWidth: .infinity, alignment: .leading)
                }
                if !editing {
                    Menu { menuItems } label: {
                        Glyph(name: "ellipsis", size: 24, color: Palette.muted).frame(minWidth: 44, minHeight: 44)
                    }.accessibilityLabel("Opciones de \(widget.title)").accessibilityFocused(focus, equals: widget.key)
                }
            }
            if editing { editControls }
            switch widget.key {
            case "week": WeekWidget(screen: screen, wide: widget.wide)
            default: ValueWidget(widget: widget, open: (editing || widget.target == nil) ? nil : { model.open(widget.target!) })
            }
        }
        .overlay(RoundedRectangle(cornerRadius: Radius.card, style: .continuous).stroke(editing ? Palette.muted : .clear, style: StrokeStyle(lineWidth: 2, dash: [6, 4])))
        .contentShape(.contextMenuPreview, RoundedRectangle(cornerRadius: Radius.card, style: .continuous))
        .contextMenu { if !editing { menuItems } }
        .frame(maxWidth: .infinity)
        .modifier(EditDrag(enabled: editing, key: widget.key) { dragged in
            // Soltar sobre un widget: el arrastrado ocupa su sitio (posición en la lista, no en la rejilla)
            move(key: dragged, to: index)
        })
    }
}

/// Arrastrar y soltar solo dentro de «Editar Hoy»; fuera, ni se levanta ni recibe.
private struct EditDrag: ViewModifier {
    let enabled: Bool
    let key: String
    let drop: (String) -> Void
    func body(content: Content) -> some View {
        if enabled {
            content.draggable(key).dropDestination(for: String.self) { items, _ in
                guard let first = items.first, first != key else { return false }
                drop(first); return true
            }
        } else { content }
    }
}

private struct ValueWidget: View {
    let widget: WidgetView
    let open: (() -> Void)?  // sin dato, el texto es el botón que lo arregla (R8 §P8, UX-R02-012)
    var body: some View {
        if let value = widget.value {
            (Text(value).font(.num(.m, .semibold, relativeTo: .title2))
                + Text(widget.unit.isEmpty ? "" : " \(widget.unit)").font(.mono(.label, relativeTo: .footnote)).foregroundColor(Palette.muted))
            if let detail = widget.detail { Secondary(detail) }
        } else {
            if let open {
                Button(action: open) { Text(widget.empty ?? "").multilineTextAlignment(.leading) }
                    .buttonStyle(TextActionStyle())
            } else { Secondary(widget.empty ?? "") }
        }
    }
}

private struct WeekWidget: View {
    let screen: TodayScreen
    let wide: Bool
    var body: some View {
        WeekDots(days: screen.weekDots)
        // Sin plan, la fuerza hecha frente a los 2 días; con plan, los minutos de cardio y la fuerza hecha
        if screen.noPlan {
            Secondary("\(screen.strengthDone) de 2 días de fuerza")
            if screen.strengthDone >= 2 {
                Text("Cumples los 2 días de fuerza").font(.ui(.secondary, .semibold, relativeTo: .subheadline)).foregroundStyle(Palette.ok)
            }
        } else {
            Secondary("Cardio \(screen.weekDone) de \(screen.weekTarget) min")
            Secondary(screen.strengthLine)
        }
        if wide {
            ForEach(screen.warnings, id: \.self) { ReasonRow(reason: Reason(text: $0, evidence: nil)) }
            ForEach(screen.info, id: \.self) { Secondary($0) }
        } else if !screen.warnings.isEmpty {
            Secondary(screen.warnings.count == 1 ? "1 aviso: ábrelo en ancho" : "\(screen.warnings.count) avisos: ábrelo en ancho", color: Palette.caution)
        }
    }
}

/// Añadir a Hoy: la lista de los que faltan y, al tocar uno, sus dos tamaños para elegir.
private struct AddWidgetSheet: View {
    @EnvironmentObject var model: AppModel
    @Environment(\.dismiss) private var dismiss
    @State private var picked: WidgetChoice? = nil

    var body: some View {
        let choices = model.core.widgetChoices().filter { !$0.inUse }
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: Space.group) {
                    if let p = picked {
                        Secondary("\(p.description_). Elige el tamaño:")
                        HStack(alignment: .top, spacing: Space.inCard) {
                            ForEach([(false, "Medio · dos por fila"), (true, "Ancho · toda la fila")], id: \.0) { wide, label in
                                Button {
                                    dismiss()
                                    model.run("\(p.title): añadido a Hoy") { try model.core.addWidget(key: p.key, wide: wide) }
                                } label: {
                                    VStack(alignment: .leading) {
                                        Text(p.title).font(.ui(.body, .bold))
                                        Spacer(minLength: 16)
                                        Secondary(label)
                                    }
                                    .frame(maxWidth: .infinity, minHeight: 96, alignment: .leading).padding(Space.group)
                                    .overlay(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous).stroke(Palette.chip, lineWidth: 1))
                                }
                                .buttonStyle(RowStyle())
                                .frame(maxWidth: wide ? .infinity : 140)
                            }
                        }
                        Button("Elegir otro") { picked = nil }.buttonStyle(TextActionStyle())
                    } else if choices.isEmpty {
                        Secondary("Ya tienes todos en Hoy.")
                    } else {
                        ForEach(choices, id: \.key) { c in
                            Button { picked = c } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: Space.hair) {
                                        Text(c.title).font(.ui(.body, .semibold))
                                        Secondary(c.description_)
                                    }.frame(maxWidth: .infinity, alignment: .leading)
                                    RowChevron()
                                }.padding(.vertical, Space.text).contentShape(Rectangle())
                            }.buttonStyle(RowStyle())
                        }
                    }
                }.padding(Space.screenX)
            }
            .background(Palette.surface)
            .navigationTitle(picked?.title ?? "Añadir a Hoy").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cerrar") { dismiss() } } }
        }
    }
}
