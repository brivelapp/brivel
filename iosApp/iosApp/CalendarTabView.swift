import SwiftUI
import Shared

/// Calendario mensual: el pasado muestra lo que hiciste de verdad y el futuro, el plan; el día elegido, debajo (punto 4 de la revisión).
struct CalendarTabView: View {
    @EnvironmentObject var model: AppModel
    @Binding var request: String?  // un día pedido desde Hoy («Esta semana», R3a P2): se elige y se enseña su mes
    var back: (() -> Void)? = nil  // abierto desde un widget de Hoy: «‹ Hoy» vuelve en un paso (regla K9 de R2)
    @State private var year = Calendar.current.component(.year, from: Date())
    @State private var month = Calendar.current.component(.month, from: Date())
    // El día elegido se ve debajo del mes; hoy al abrir
    @State private var selected: String = {
        let f = DateFormatter()
        f.calendar = Calendar(identifier: .gregorian)
        f.locale = Locale(identifier: "en_US_POSIX")
        f.dateFormat = "yyyy-MM-dd"
        return f.string(from: Date())
    }()

    var body: some View {
        let _ = model.version
        let screen = model.core.month(year: Int32(clamping: year), month: Int32(clamping: month))
        ScrollViewReader { proxy in
        ScrollView {
            VStack(spacing: Space.cards) {
                if let back { BackToToday(action: back).frame(maxWidth: .infinity, alignment: .leading) }
                HStack {
                    Button { if month == 1 { month = 12; year -= 1 } else { month -= 1 } } label: { Glyph(name: "chevron_left").frame(width: 44, height: 44) }
                        .buttonStyle(RowStyle()).accessibilityLabel("Mes anterior")
                    Text(screen.title).font(.screenTitle)
                    Spacer()
                    Button { if month == 12 { month = 1; year += 1 } else { month += 1 } } label: { Glyph(name: "chevron_right").frame(width: 44, height: 44) }
                        .buttonStyle(RowStyle()).accessibilityLabel("Mes siguiente")
                }
                WholePlanSection().id("plan")  // encima del mes: debajo quedaba tras toda la semana (Gabriel, 2026-12-30)
                HStack {
                    ForEach(["L", "M", "X", "J", "V", "S", "D"], id: \.self) {
                        Text($0).font(.caption12).foregroundStyle(Palette.muted).frame(maxWidth: .infinity)
                    }
                }
                ForEach(Array(screen.weeks.enumerated()), id: \.offset) { _, week in
                    HStack(spacing: Space.tight) {
                        ForEach(Array(week.enumerated()), id: \.offset) { _, d in
                            Button { selected = d.date } label: { DayCell(day: d, selected: d.date == selected) }.buttonStyle(RowStyle())
                                .accessibilityAddTraits(d.date == selected ? .isSelected : [])
                        }
                    }
                }
                HStack(spacing: Space.text) {
                    Glyph(name: "sport_running", size: 16, color: Palette.muted)
                    Text("planificada").font(.ui(.label)).foregroundStyle(Palette.muted)
                    Glyph(name: "check", size: 16, color: Palette.ok).padding(.leading, Space.row)
                    Text("hecha").font(.ui(.label)).foregroundStyle(Palette.muted)
                    Spacer()
                }
                if let week = try? model.core.calendarWeek(date: selected) { WeekCard(week: week, selected: $selected) }
                DayDetail(date: selected, cell: screen.weeks.flatMap { $0 }.first { $0.date == selected })
                    .id(selected)  // sin arrastrar lo abierto de otro día
            }.padding(.horizontal, Space.screenX).padding(.vertical, Space.screenY)
        }
        // `-plan YES` al lanzar: el plan abierto y a la vista, para las capturas del CI
        .onAppear { if UserDefaults.standard.bool(forKey: "plan") { proxy.scrollTo("plan", anchor: .top) } }
        }
        .background(Palette.bg)
        .onChange(of: request, initial: true) { _, day in
            guard let day else { return }
            let parts = day.split(separator: "-").compactMap { Int($0) }
            if parts.count == 3 { year = parts[0]; month = parts[1]; selected = day }
            request = nil
        }
    }
}

private func weekTitle(_ w: PlanWeek) -> String { w.isCurrent ? "Esta semana" : "Semana del \(w.title)" }

private func weekDetail(_ w: PlanWeek) -> String {
    if let race = w.race { return "Carrera: \(race)" }
    return w.key ?? "Solo fuerza"
}

/// El plan entero de un vistazo: cada semana hasta la carrera (o lo que queda del bloque) con su fase y su carga. Cerrado,
/// solo su línea, que el núcleo da sin calcular el plan: el mes ya no lo paga en cada visita y cada cambio (R3a P8 A).
private struct WholePlanSection: View {
    @EnvironmentObject var model: AppModel
    @State private var open = UserDefaults.standard.bool(forKey: "plan")

    var body: some View {
        let _ = model.version
        if let subtitle = model.core.planSubtitle() {
            Module {
                Button { withAnimation(Motion.short) { open.toggle() } } label: {
                    HStack(spacing: Space.inCard) {
                        VStack(alignment: .leading, spacing: Space.hair) {
                            Text("El plan entero").font(.section)
                            Secondary(subtitle)
                        }.multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading)
                        RowChevron(open: open)
                    }
                }.buttonStyle(RowStyle()).accessibilityValue(open ? "abierto" : "cerrado")
                if open, let plan = model.core.planOverview() {
                    // Con todo en una línea al lado de las horas, el texto grande lo dejaba en una columna de una palabra.
                    // Si un título no cabe con sus horas, en todas las semanas van debajo (no unas a la derecha y otras no)
                    ViewThatFits(in: .horizontal) {
                        weeks(plan.weeks, hoursBelow: false)
                        weeks(plan.weeks, hoursBelow: true)
                    }
                    Source(text: "Las semanas que vienen se ajustan a lo que vayas haciendo.")
                }
            }
        }
    }

    private func weeks(_ weeks: [PlanWeek], hoursBelow: Bool) -> some View {
        VStack(alignment: .leading, spacing: Space.inCard) {
            ForEach(weeks, id: \.monday) { w in
                let hours = Text(w.time).font(.mono(.body, .semibold)).fixedSize()
                VStack(alignment: .leading, spacing: Space.hair) {
                    HStack(alignment: .lastTextBaseline, spacing: Space.inCard) {
                        Text(weekTitle(w)).font(.ui(.body, w.isCurrent ? .bold : .semibold)).fixedSize(horizontal: !hoursBelow, vertical: false)
                        if !hoursBelow { Spacer(minLength: 0); hours }
                    }
                    if hoursBelow { hours }
                    if let phase = w.phase { Secondary(phase) }
                    Source(text: weekDetail(w))
                }
            }
        }
    }
}

private struct DayCell: View {
    let day: CalendarDay
    let selected: Bool
    var body: some View {
        let done = day.done.count + day.manual.count
        VStack(alignment: .leading, spacing: Space.hair) {
            // Con letra de accesibilidad, «30» se partía en «3 / 0» en el iPhone SE (lámina mover, CI 48264196437)
            Text("\(day.dayOfMonth)").font(.mono(.caption, relativeTo: .caption)).lineLimit(1).minimumScaleFactor(0.5)
                .foregroundStyle(day.inMonth ? Color.primary : Palette.muted)
            // fuera de la escala: 1 punto entre los dos iconos de la celda del día, que no tiene sitio para más
            HStack(spacing: 1) { ForEach(Array(day.planned.prefix(2).enumerated()), id: \.offset) { _, p in Glyph(name: sportIcon(p.sport), size: 14, color: Palette.muted) } }  // fuera de la escala
            if done > 0 {
                HStack(spacing: 1) {  // fuera de la escala: como los iconos de arriba
                    Glyph(name: "check", size: 14, color: Palette.ok).accessibilityLabel("Hecha")
                    if done > 1 { Text("\(done)").font(.mono(.caption, relativeTo: .caption2)).foregroundStyle(Palette.ok) }
                }
            }
            Spacer(minLength: 0)
        }
        .padding(Space.tight)
        .frame(maxWidth: .infinity, minHeight: 56, alignment: .topLeading)
        .background(selected ? Palette.okSoft : day.inMonth ? Palette.surface : Palette.bg)
        .clipShape(RoundedRectangle(cornerRadius: Radius.badge, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: Radius.badge, style: .continuous).stroke(day.isToday ? Palette.ok : .clear, lineWidth: 2))
    }
}

/// La semana del día elegido, debajo del mes (opción C; Gabriel, 2026-12-30): tocar un día lo abre debajo, y cada sesión que
/// se puede mover lleva «Mover» a la vista. Los textos son del núcleo (CalendarWeek.kt).
private struct WeekCard: View {
    private struct Moving: Identifiable {
        let date: String
        let slot: String
        var id: String { "\(date)|\(slot)" }
    }
    @EnvironmentObject var model: AppModel
    @Environment(\.dynamicTypeSize) private var typeSize
    let week: CalendarWeek
    @Binding var selected: String
    @State private var moving: Moving?
    @State private var chosen: (Moving, String)?  // el día elegido en la hoja: se mueve al cerrarse, como desde el día
    @AccessibilityFocusState private var onTitle: Bool

    var body: some View {
        Module {
            VStack(alignment: .leading, spacing: Space.hair) {
                Text(week.title).font(.ui(.headline, .bold, relativeTo: .headline)).accessibilityAddTraits(.isHeader).accessibilityFocused($onTitle)
                if !week.totals.isEmpty { Secondary(week.totals) }
            }
            VStack(spacing: 0) {
                ForEach(week.days, id: \.date) { d in
                    let on = d.date == selected
                    HStack(spacing: Space.row) {
                        Button { selected = d.date } label: { row(d) }.buttonStyle(RowStyle())
                            .accessibilityElement(children: .ignore).accessibilityLabel(spoken(d)).accessibilityAddTraits(on ? [.isButton, .isSelected] : .isButton)
                        VStack(spacing: Space.row) {
                            ForEach(d.sessions.filter { $0.movable }, id: \.slot) { s in
                                Button("Mover") { moving = Moving(date: d.date, slot: s.slot ?? "") }
                                    .buttonStyle(TextActionStyle(fill: on ? Palette.surface : Palette.chip)).fixedSize()
                                    .accessibilityLabel("Mover \(s.title), \(d.spoken)")
                            }
                        }
                    }
                    .padding(.horizontal, Space.row).padding(.vertical, Space.text).frame(minHeight: 48)
                    .background(on ? Palette.okSoft : Palette.surface).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
                }
            }
        }
        .sheet(item: $moving, onDismiss: {
            guard let (from, to) = chosen else { return }
            chosen = nil
            model.run(focus: { onTitle = true }) { try model.core.moveSession(date: from.date, slot: from.slot, to: to) }
        }) { m in MoveSheetView(date: m.date, slot: m.slot) { chosen = (m, $0) } }
    }

    private func spoken(_ d: WeekDayRow) -> String {
        let what = d.sessions.map { "\($0.title), \($0.detail)\($0.done ? ", hecha" : "")" }.joined(separator: "; ")
        return "\(d.spoken): \(what.isEmpty ? d.empty : what)"
    }

    @ViewBuilder private func row(_ d: WeekDayRow) -> some View {
        // Con letra de accesibilidad, el día encima: al lado aplastaba el nombre de la sesión
        let layout = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: Space.hair)) : AnyLayout(HStackLayout(spacing: Space.row))
        layout {
            Text(d.label).font(.ui(.label, d.isToday ? .bold : .regular, relativeTo: .footnote))
                .foregroundStyle(!d.isToday ? Palette.muted : d.date == selected ? Palette.text : Palette.ok)  // el verde sobre okSoft se queda en 4,4:1
                .fixedSize().frame(minWidth: 56, alignment: .leading)
            VStack(alignment: .leading, spacing: Space.tight) {
                if d.sessions.isEmpty { Secondary(d.empty) }
                ForEach(Array(d.sessions.enumerated()), id: \.offset) { _, s in
                    HStack(spacing: Space.row) {
                        Glyph(name: s.done ? "check" : sportIcon(s.sport), size: 16, color: s.done ? Palette.ok : Palette.muted)
                        VStack(alignment: .leading, spacing: 0) {
                            Text(s.title).font(.ui(.body, .semibold)).multilineTextAlignment(.leading)
                            Secondary(s.detail)
                        }
                    }
                }
            }.frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

private struct DayDetail: View {
    @EnvironmentObject var model: AppModel
    let date: String
    let cell: CalendarDay?

    var body: some View {
        let _ = model.version
        let day = try? model.core.day(date: date)
        VStack(alignment: .leading, spacing: Space.group) {
            Text(ScreensKt.dateLabel(date: date)).font(.ui(.title, .heavy, relativeTo: .title2))
            // Lo hecho que no cuenta por ninguna sesión del plan: la misma tarjeta que la planificada, y se abre
            ForEach(Array((cell?.done ?? []).filter { $0.outside }.enumerated()), id: \.offset) { _, a in DoneCard(activity: a) }
            if let day { DayContent(day: day, today: day.isToday) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, Space.row)
    }
}
