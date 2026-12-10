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
        let screen = model.core.month(year: Int32(year), month: Int32(month))
        ScrollViewReader { proxy in
        ScrollView {
            VStack(spacing: Space.cards) {
                if let back { BackToToday(action: back).frame(maxWidth: .infinity, alignment: .leading) }
                HStack {
                    Button { if month == 1 { month = 12; year -= 1 } else { month -= 1 } } label: { Glyph(name: "chevron_left") }
                        .frame(width: 44, height: 44).accessibilityLabel("Mes anterior")
                    Text(screen.title).font(.screenTitle)
                    Spacer()
                    Button { if month == 12 { month = 1; year += 1 } else { month += 1 } } label: { Glyph(name: "chevron_right") }
                        .frame(width: 44, height: 44).accessibilityLabel("Mes siguiente")
                }
                HStack {
                    ForEach(["L", "M", "X", "J", "V", "S", "D"], id: \.self) {
                        Text($0).font(.caption12).foregroundStyle(Palette.muted).frame(maxWidth: .infinity)
                    }
                }
                ForEach(Array(screen.weeks.enumerated()), id: \.offset) { _, week in
                    HStack(spacing: Space.tight) {
                        ForEach(Array(week.enumerated()), id: \.offset) { _, d in
                            DayCell(day: d, selected: d.date == selected).onTapGesture { selected = d.date }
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
                DayDetail(date: selected, cell: screen.weeks.flatMap { $0 }.first { $0.date == selected })
                    .id(selected)  // sin arrastrar lo abierto de otro día
                WholePlanSection().id("plan")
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

private func hoursText(_ min: Int) -> String {
    if min < 60 { return "\(min) min" }
    return min % 60 > 0 ? "\(min / 60) h \(min % 60) min" : "\(min / 60) h"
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
                Text("El plan entero").font(.section)
                Secondary(subtitle)
                if !open {
                    Button("Ver semana a semana") { open = true }.buttonStyle(SecondaryStyle())
                } else if let plan = model.core.planOverview() {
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
                let hours = Text(hoursText(Int(w.minutes))).font(.mono(.body, .semibold)).fixedSize()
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

private struct DayDetail: View {
    @EnvironmentObject var model: AppModel
    let date: String
    let cell: CalendarDay?

    var body: some View {
        let _ = model.version
        let day = try? model.core.day(date: date)
        VStack(alignment: .leading, spacing: Space.group) {
            Text(ScreensKt.dateLabel(date: date)).font(.ui(.title, .heavy, relativeTo: .title2))
            ForEach(Array((cell?.done ?? []).enumerated()), id: \.offset) { _, a in
                Module(background: Palette.okSoft) {
                    Text(a.title).font(.section)
                    if let source = a.source { Source(text: source) }
                    Secondary("\(a.minutes) min" + (a.start.map { " a las \($0)" } ?? ""))
                }
            }
            if let day { DayContent(day: day, today: day.isToday) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, Space.row)
    }
}
