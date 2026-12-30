import SwiftUI
import Shared

// Piezas del perfil (lienzo de Pulso, opción B, 2026-11-03), compartidas por el Perfil y la bienvenida: deportes sin
// «Caminar» (siempre cuenta), la semana como barras que se suben y bajan con el dedo, fuerza, nivel y año.

let sportNames = ["running": "Correr", "cycling": "Bici", "swimming_pool": "Nadar"]
private let weekDays = ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"]
let strengthChoices = [("gym", "Gimnasio", "Con máquinas, barras y mancuernas"),
                       ("bodyweight", "En casa", "Con tu peso y poco material"),
                       ("none", "Sin fuerza", "Solo resistencia")]
let levelChoices = [("beginner", "Empiezo", "Hace meses que no entreno"),
                    ("intermediate", "A veces", "Una o dos veces por semana"),
                    ("advanced", "A menudo", "Tres o más veces por semana")]

/// Correr, bici y nadar como pastillas con icono. Caminar no aparece: siempre cuenta.
struct SportPicker: View {
    let cardio: [String]
    let onChange: ([String]) -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: Space.inCard) {
            Flow(spacing: Space.row) {
                ForEach(TextsKt.PICKABLE_CARDIO, id: \.self) { sport in
                    let on = cardio.contains(sport)
                    Button { onChange(TextsKt.toggleCardio(cardio: cardio, sport: sport)) } label: {
                        HStack(spacing: Space.row) {
                            Glyph(name: sportIcon(sport), size: 20, color: on ? Palette.onOk : Palette.text)
                            Text(sportNames[sport] ?? sport).font(.ui(.body, on ? .bold : .semibold))
                        }
                        .padding(.horizontal, Space.screenY).frame(minHeight: 48)
                        .foregroundStyle(on ? Palette.onOk : Palette.text)
                        .glass(on ? Palette.ok : Palette.chip, tint: on ? Palette.ok : nil, in: Capsule())
                    }
                    .buttonStyle(RowStyle())
                    .accessibilityAddTraits(on ? .isSelected : [])
                }
            }
        }
    }
}

/// La semana con − y + de 15 en 15 minutos (decidido el 2026-11-23: solo botones, sin deslizador); la cifra también se
/// escribe. Sin minutos, ese día es de descanso. `onCommit` llega con cada cambio.
struct WeekBars: View {
    let days: [String: Int]
    var onCommit: ([String: Int]) -> Void = { _ in }
    @State private var live: [String: Int]?
    private let top = Int(TextsKt.MAX_DAY_MINUTES)
    private let order = ["MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN"]
    @ScaledMetric(relativeTo: .body) private var fieldWidth: CGFloat = 56
    @Environment(\.dynamicTypeSize) private var typeSize

    private func put(_ day: String, _ minutes: Int) {
        var next = live ?? days
        next[day] = min(top, max(0, minutes))
        live = next
        onCommit(next)
    }

    var body: some View {
        let shown = live ?? days
        let count = shown.values.filter { $0 > 0 }.count
        VStack(alignment: .leading, spacing: Space.row) {
            TitleRow {
                Secondary(count == 1 ? "1 día" : "\(count) días")
            } trailing: {
                Text(TextsKt.weekTimeText(days: shown.mapValues { KotlinInt(int: Int32(clamping: $0)) }))
                    .font(.num(.s, .semibold)).foregroundStyle(Palette.ok)
            }
            VStack(spacing: 0) {
                ForEach(Array(order.enumerated()), id: \.offset) { i, d in
                    let m = shown[d] ?? 0
                    let name = TextsKt.WEEKDAY_LABEL[d] ?? d
                    if i > 0 { Divider() }
                    // Con letra de accesibilidad, el día en su fila: al lado de los botones se partía letra a letra (CI 52644855587)
                    let row = typeSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: Space.text)) : AnyLayout(HStackLayout(spacing: Space.row))
                    row {
                        Text(name).font(.ui(.body, m > 0 ? .bold : .regular)).foregroundStyle(m == 0 ? Palette.muted : Palette.text)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        HStack(spacing: Space.row) {
                            step("minus", "Menos minutos el \(name.lowercased())", enabled: m > 0) { put(d, m - 15) }
                            TextField("—", text: Binding(get: { m == 0 ? "" : "\(m)" }, set: { put(d, Int($0.filter(\.isNumber).prefix(3)) ?? 0) }))
                                .keyboardType(.numberPad).multilineTextAlignment(.center).font(.num(.s, .semibold))
                                .frame(width: fieldWidth).accessibilityLabel("Minutos el \(name.lowercased())")
                            step("plus", "Más minutos el \(name.lowercased())", enabled: m < top) { put(d, m + 15) }
                        }
                    }.padding(.horizontal, Space.cards).padding(.vertical, typeSize.isAccessibilitySize ? Space.row : 0).frame(minHeight: 56)
                }
            }
            .background(Palette.surface).clipShape(RoundedRectangle(cornerRadius: Radius.group, style: .continuous))
        }
        .onChange(of: days) { _, _ in live = nil }
    }

    private func step(_ icon: String, _ label: String, enabled: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Glyph(name: icon, size: 20, color: enabled ? Palette.text : Palette.muted).frame(width: 40, height: 40)
                .background(Palette.chip.opacity(enabled ? 1 : 0.4)).clipShape(Circle())
        }.buttonStyle(RowStyle()).disabled(!enabled).accessibilityLabel(label)
    }
}

/// Opciones cortas en una sola fila (fuerza y nivel en el Perfil). Si con el texto grande del sistema no caben enteras,
/// van una debajo de otra.
struct Segmented: View {
    let options: [(String, String)]
    let selected: String
    let onSelect: (String) -> Void

    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: Space.tight) { buttons(oneLine: true) }
                .padding(Space.tight).glass(Palette.chip, in: RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
            VStack(spacing: Space.tight) { buttons(oneLine: false) }
                .padding(Space.tight).glass(Palette.chip, in: RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
        }
    }

    private func buttons(oneLine: Bool) -> some View {
        ForEach(options, id: \.0) { key, label in
            let on = key == selected
            Button { onSelect(key) } label: {
                Text(label).font(.ui(.secondary, on ? .bold : .semibold)).fixedSize(horizontal: oneLine, vertical: false)
                    .padding(.horizontal, Space.row).frame(maxWidth: .infinity, minHeight: 48)
                    .foregroundStyle(on ? Palette.onOk : Palette.text)
                    .glass(on ? Palette.ok : Color.clear, tint: Palette.ok, in: RoundedRectangle(cornerRadius: Radius.badge, style: .continuous), enabled: on)
            }
            .buttonStyle(RowStyle())
            .accessibilityAddTraits(on ? .isSelected : [])
        }
    }
}

/// Opciones con explicación, una por tarjeta (fuerza y nivel en la bienvenida).
struct ChoiceCards: View {
    let options: [(String, String, String)]
    let selected: String
    let onSelect: (String) -> Void

    var body: some View {
        VStack(spacing: Space.inCard) {
            ForEach(options, id: \.0) { key, title, detail in
                let on = key == selected
                Button { onSelect(key) } label: {
                    Module(accent: on ? Palette.ok : nil, background: on ? Palette.okSoft : Palette.surface) {
                        Text(title).font(.section).foregroundStyle(Palette.text)
                        Secondary(detail)
                    }
                }
                .buttonStyle(RowStyle())
                .accessibilityAddTraits(on ? .isSelected : [])
            }
        }
    }
}

func ageOk(_ year: Int?) -> Bool {
    guard let year else { return false }
    return TextsKt.ageAllowed(birthYear: Int32(clamping: year), currentYear: Int32(clamping: Calendar.current.component(.year, from: Date())))
}
