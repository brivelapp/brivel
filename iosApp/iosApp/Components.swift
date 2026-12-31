import SwiftUI
import UIKit
import Shared

/// Pulso (docs/DISENO_PULSO.md): tonos de bosque y piel, formas suaves; el color dice cómo estás. Mismos valores en Android.
enum Palette {
    static let bg = Color(light: 0xF3F0E9, dark: 0x0F1412)
    static let surface = Color(light: 0xFFFFFF, dark: 0x18201C)
    static let chip = Color(light: 0xECE7DC, dark: 0x243029)
    static let text = Color(light: 0x1B2420, dark: 0xEEF2EE)
    static let muted = Color(light: 0x5D6762, dark: 0xA3B0A8)
    static let ok = Color(light: 0x1F7A5C, dark: 0x5FD3A4)
    static let onOk = Color(light: 0xFFFFFF, dark: 0x0B1F16)
    static let okSoft = Color(light: 0xDCEFE5, dark: 0x16302A)
    static let band = Color(light: 0xCDE8DA, dark: 0x1E4A3B)
    static let caution = Color(light: 0x8C5A00, dark: 0xF2B95A)  // #9A6400 daba 4,1:1 sobre cautionSoft
    static let cautionSoft = Color(light: 0xF6E7C8, dark: 0x3A2E17)
    static let danger = Color(light: 0xB3402A, dark: 0xFF8A73)
    static let inverseOk = Color(light: 0x5FD3A4, dark: 0x1F7A5C)  // «Deshacer» sobre el aviso, de fondo `text` (8,59:1 y 4,65:1, R9)
    // Las zonas no cambian con el modo: son el mismo código de color en la app, el reloj y la documentación
    static let zones: [String: Color] = ["Z1": Color(hex: 0x4ECDC4), "Z2": Color(hex: 0x45B7D1), "Z3": Color(hex: 0xFFA500),
                                         "Z4": Color(hex: 0xFF6B35), "Z5": Color(hex: 0xFF4757), "Z6": Color(hex: 0xC0392B)]
    static let onZone = Color(hex: 0x0B1F22)
    /// Los dibujos de los ejercicios: el papel de cada marca (FigureG.kt), como roleColors de Figure.kt.
    static let figure: [String: Color] = ["floor": Color(light: 0xC9C2B3, dark: 0x34423B), "equip": Color(light: 0xC9C2B3, dark: 0x34423B),
                                          "far": Color(light: 0x8C968F, dark: 0x7E8B84), "okFar": Color(light: 0x5E9C84, dark: 0x3C8A6B),
                                          "near": text, "ok": ok, "plate": Color(light: 0x7D766A, dark: 0x5C6B63), "hub": surface,
                                          "sil": Color(light: 0xE4DED2, dark: 0x2A3630)]
}

extension UIColor {
    convenience init(hex: UInt32) {
        self.init(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
    }
}

extension Color {
    init(hex: UInt32) { self.init(uiColor: UIColor(hex: hex)) }
    init(light: UInt32, dark: UInt32) {
        self.init(uiColor: UIColor { $0.userInterfaceStyle == .dark ? UIColor(hex: dark) : UIColor(hex: light) })
    }
}

// Escala única de Pulso (R6 §3 reconciliada; decisión 4 de Gabriel, 2026-12-09): los mismos valores y nombres en
// web/src/styles.css (:root) y Theme.kt. Ni un tamaño suelto en las pantallas (scripts/reglas.mjs). La letra crece con
// el tamaño de texto del sistema (`relativeTo`); el espacio y el radio, no.

/// Movimiento (R4 P-07, docs/DISENO_PULSO.md «Movimiento»): los mismos tokens que web/src/styles.css y Motion.kt. El empuje
/// de una pantalla y el deslizar desde el borde, las hojas y las alertas son los del sistema y no se tocan; esto es lo
/// propio (pulsar, desplegar, bajar hasta una métrica). «Reducir movimiento» se lee SOLO aquí (`reduce`): sin él, nada se
/// anima y no hay escala al pulsar. Ningún `withAnimation {` ni `.animation(` fuera de este enum (scripts/reglas.mjs).
enum Motion {
    static var reduce: Bool { UIAccessibility.isReduceMotionEnabled }
    static var press: Animation? { reduce ? nil : .smooth(duration: 0.1) }
    static var short: Animation? { reduce ? nil : .smooth(duration: 0.2) }
    static var medium: Animation? { reduce ? nil : .smooth(duration: 0.3) }
    /// La escala de un botón pulsado: 0,98, o ninguna con «reducir movimiento» (queda la opacidad).
    static func pressScale(_ pressed: Bool) -> CGFloat { pressed && !reduce ? 0.98 : 1 }
}

/// Espacio: 11 valores.
enum Space {
    static let hair: CGFloat = 2        // subtítulo pegado al título
    static let tight: CGFloat = 4       // segmentos, pasos, cifra y unidad
    static let text: CGFloat = 6        // título → motivos, etiqueta → valor
    static let row: CGFloat = 8         // chips y botones en fila
    static let inCard: CGFloat = 10     // entre piezas de una tarjeta
    static let group: CGFloat = 12      // widgets en rejilla, bloques de una sección
    static let cards: CGFloat = 14      // entre tarjetas; relleno de StateCard
    static let screenY: CGFloat = 16    // arriba y abajo
    static let screenX: CGFloat = 18    // margen lateral de todas las pantallas y hojas; relleno de Module
    static let section: CGFloat = 24    // antes de un título de grupo; final de una subpantalla
    static let screenXWide: CGFloat = 32  // margen en el iPad ancho
}

/// Radio: 7 valores (la cápsula es `Capsule()`); la hoja, la del sistema.
enum Radius {
    static let card: CGFloat = 24
    static let group: CGFloat = 20
    static let inset: CGFloat = 16
    static let badge: CGFloat = 12
    static let cell: CGFloat = 8
    static let mark: CGFloat = 4
}

/// Letra de la interfaz (Figtree): 10 tamaños. Cualquiera puede ir en Mono para cifras en columna.
enum TextSize: CGFloat {
    case caption = 12, label = 13, secondary = 14, body = 15, headline = 17, title = 20
    case cardTitle = 22  // revisa la decisión del 2026-10-29 (24): decisión 4 de Gabriel, 2026-12-09
    case screenTitle = 26, question = 30, display = 36
}

/// Cifras grandes (IBM Plex Mono 600); `far` solo en la pantalla completa (sesión de fuerza, grabar): se lee a un metro.
enum NumSize: CGFloat {
    case s = 17, m = 22, l = 28, xl = 48, far = 64
}

/// Objetivos de toque.
enum Target {
    static let min: CGFloat = 44
    static let button: CGFloat = 50
    static let row: CGFloat = 56
    static let large: CGFloat = 56  // barra de acción de la pantalla completa (− / +: 64 × 56)
}

/// Figtree para la interfaz e IBM Plex Mono para los números, empaquetadas (OFL); crecen con el tamaño de texto del sistema.
extension Font {
    static func ui(_ size: CGFloat, _ weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
        .custom("Figtree", size: size, relativeTo: style).weight(weight)
    }
    static func mono(_ size: CGFloat, _ weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
        .custom("IBM Plex Mono", size: size, relativeTo: style).weight(weight)
    }
    static func ui(_ size: TextSize, _ weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
        ui(size.rawValue, weight, relativeTo: style)
    }
    static func mono(_ size: TextSize, _ weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
        mono(size.rawValue, weight, relativeTo: style)
    }
    /// Cifra grande en Plex Mono (`num.*` de la escala).
    static func num(_ size: NumSize, _ weight: Font.Weight = .regular, relativeTo style: Font.TextStyle = .body) -> Font {
        mono(size.rawValue, weight, relativeTo: style)
    }
    static let screenTitle = ui(TextSize.screenTitle, .heavy, relativeTo: .largeTitle)
    static let cardTitle = ui(TextSize.cardTitle, .heavy, relativeTo: .title)
    static let section = ui(TextSize.body, .bold, relativeTo: .headline)
    static let body15 = ui(TextSize.body, relativeTo: .subheadline)
    static let small = ui(TextSize.secondary, relativeTo: .subheadline)
    static let caption12 = ui(TextSize.caption, relativeTo: .caption)
}

/// Registra las fuentes del paquete de la app al arrancar.
func registerFonts() {
    for url in Bundle.main.urls(forResourcesWithExtension: "ttf", subdirectory: nil) ?? [] {
        CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
    }
}

func sportLabel(_ sport: String) -> String { TextsKt.SPORT_LABEL[sport] ?? sport }

func sportIcon(_ sport: String) -> String {
    switch sport {
    case "running": return "sport_running"
    case "cycling": return "sport_cycling"
    case "swimming_pool", "swimming_open": return "sport_swimming"
    case "walking": return "sport_walking"
    default: return "sport_strength"
    }
}

/// Tarjeta base: superficie, radio 24 y relleno 18. `accent` la remarca (sesión hecha).
private struct InCardKey: EnvironmentKey { static let defaultValue = false }

extension EnvironmentValues {
    /// Dentro de una tarjeta que se ha abierto (`Fold`): lo que lleva dentro no pinta otra tarjeta suelta, es la misma.
    var inCard: Bool {
        get { self[InCardKey.self] }
        set { self[InCardKey.self] = newValue }
    }
}

struct Module<Content: View>: View {
    var accent: Color? = nil
    var background: Color = Palette.surface
    var fills = false  // en una rejilla: tan alta como la de al lado
    @ViewBuilder var content: Content
    @Environment(\.inCard) private var inCard

    var body: some View {
        let flat = inCard && accent == nil
        VStack(alignment: .leading, spacing: Space.inCard) { content }
            .frame(maxWidth: .infinity, maxHeight: fills ? .infinity : nil, alignment: .topLeading)
            .padding(flat ? 0 : Space.screenX)
            .background(flat ? Color.clear : background)
            .clipShape(RoundedRectangle(cornerRadius: Radius.card, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: Radius.card, style: .continuous).stroke(accent ?? .clear, lineWidth: 1.5))
    }
}

/// Título de pantalla con su subtítulo (fecha, periodo).
/// Cabecera «título primero» (R5 §P1): el título de 26 siempre en el mismo sitio, en una caja de 44 como la acción de la
/// derecha y el «volver» de la izquierda; debajo, el subtítulo de 14.
struct ScreenTitle<Leading: View, Trailing: View>: View {
    let text: String
    var subtitle: String?
    let leading: Leading
    let trailing: Trailing
    init(text: String, subtitle: String? = nil, @ViewBuilder leading: () -> Leading, @ViewBuilder trailing: () -> Trailing) {
        self.text = text; self.subtitle = subtitle; self.leading = leading(); self.trailing = trailing()
    }
    var body: some View {
        HStack(alignment: .top, spacing: Space.tight) {
            leading
            VStack(alignment: .leading, spacing: Space.hair) {
                Text(text).font(.screenTitle).frame(minHeight: 44, alignment: .leading).accessibilityAddTraits(.isHeader)
                if let subtitle { Text(subtitle).font(.ui(.secondary, .medium, relativeTo: .subheadline)).foregroundStyle(Palette.muted) }
            }.frame(maxWidth: .infinity, alignment: .leading)
            trailing
        }.padding(.top, Space.row)
    }
}

extension ScreenTitle where Leading == EmptyView, Trailing == EmptyView {
    init(text: String, subtitle: String? = nil) { self.init(text: text, subtitle: subtitle, leading: { EmptyView() }, trailing: { EmptyView() }) }
}

/// El «volver» de una subpantalla: chevron de 24 dentro de 44.
struct BackButton: View {
    let label: String
    let action: () -> Void
    var body: some View {
        Button(action: action) { Glyph(name: "chevron_left", size: 24).frame(minWidth: 44, minHeight: 44).contentShape(Rectangle()) }
            .buttonStyle(RowStyle()).accessibilityLabel(label)
    }
}

struct Secondary: View {
    let text: String
    var color: Color = Palette.muted
    init(_ text: String, color: Color = Palette.muted) { self.text = text; self.color = color }
    var body: some View { Text(text).font(.small).foregroundStyle(color) }
}

struct Glyph: View {
    let name: String
    var size: CGFloat = 22
    var color: Color = Palette.text
    var body: some View { Image(name).renderingMode(.template).resizable().frame(width: size, height: size).foregroundStyle(color) }
}

/// Icono de deporte en su pastilla, como en la cabecera de la sesión.
struct SportBadge: View {
    let sport: String
    var size: CGFloat = 36
    var body: some View {
        Glyph(name: sportIcon(sport), size: size * 0.56)
            .frame(width: size, height: size)
            .background(Palette.chip)
            .clipShape(RoundedRectangle(cornerRadius: Radius.badge, style: .continuous))
            .accessibilityLabel(sportLabel(sport))
    }
}

struct ZoneChip: View {
    let zone: String
    var body: some View {
        // Mínimos y no medidas fijas: con el texto grande del sistema, «Z2» no cabía en 24 puntos de alto
        Text(zone).font(.mono(.caption, .semibold, relativeTo: .caption)).foregroundStyle(zone == "Z6" ? .white : Palette.onZone)  // el oscuro daba 3,1:1 en Z6
            .padding(.horizontal, Space.text)
            .frame(minWidth: 40, minHeight: 24).background(Palette.zones[zone] ?? Palette.chip).clipShape(Capsule())
    }
}

/// Como FlowRow en Android: en fila mientras quepan, y lo que no cabe baja a la línea siguiente. Cada pieza mide lo que
/// pide su contenido (como mucho, el ancho entero), así que ninguna se parte a media palabra.
struct Flow: Layout {
    var spacing: CGFloat = 8

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let rows = arrange(proposal.width ?? .infinity, subviews)
        return CGSize(width: rows.map { $0.width }.max() ?? 0,
                      height: rows.map { $0.height }.reduce(0, +) + spacing * CGFloat(max(rows.count - 1, 0)))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for row in arrange(bounds.width, subviews) {
            var x = bounds.minX
            for (i, size) in row.items {
                subviews[i].place(at: CGPoint(x: x, y: y + (row.height - size.height) / 2), proposal: ProposedViewSize(size))
                x += size.width + spacing
            }
            y += row.height + spacing
        }
    }

    private func arrange(_ width: CGFloat, _ subviews: Subviews) -> [(items: [(Int, CGSize)], width: CGFloat, height: CGFloat)] {
        var rows: [(items: [(Int, CGSize)], width: CGFloat, height: CGFloat)] = []
        for (i, view) in subviews.enumerated() {
            let ideal = view.sizeThatFits(.unspecified)
            let size = ideal.width <= width ? ideal : view.sizeThatFits(ProposedViewSize(width: width, height: nil))
            if let last = rows.last, last.width + spacing + size.width <= width {
                rows[rows.count - 1].items.append((i, size))
                rows[rows.count - 1].width += spacing + size.width
                rows[rows.count - 1].height = max(last.height, size.height)
            } else {
                rows.append(([(i, size)], size.width, size.height))
            }
        }
        return rows
    }
}

/// En fila si cabe; si no (texto grande del sistema, pantalla estrecha), uno debajo de otro. Para botones y opciones.
struct FitRow<Content: View>: View {
    var spacing: CGFloat = 8
    @ViewBuilder var content: Content
    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(spacing: spacing) { content }
            VStack(alignment: .leading, spacing: spacing) { content }
        }
    }
}

/// Un título con su dato a la derecha; si con el texto grande no caben juntos, el dato baja a la línea siguiente.
struct TitleRow<Title: View, Trailing: View>: View {
    @ViewBuilder var title: Title
    @ViewBuilder var trailing: Trailing
    var body: some View {
        ViewThatFits(in: .horizontal) {
            HStack(alignment: .lastTextBaseline) { title; Spacer(minLength: 10); trailing }
            VStack(alignment: .leading, spacing: Space.tight) { title; trailing }
        }
    }
}

extension View {
    /// En iPad o en horizontal, una columna centrada de 640 puntos: a todo lo ancho, botones y barras medían un palmo.
    func readableWidth() -> some View { frame(maxWidth: 640).frame(maxWidth: .infinity).background(Palette.bg.ignoresSafeArea()).clearEdges() }

    /// Una barra con texto o marcas sobre lo que se desliza: el contenido se desvanece al llegar a ella, sin corte. Si solo
    /// lleva botones con su propio fondo no hace falta: flotan.
    func fadingBar(_ edge: VerticalEdge) -> some View {
        background(LinearGradient(stops: [.init(color: Palette.bg, location: 0.75), .init(color: Palette.bg.opacity(0), location: 1)],
                                  startPoint: edge == .top ? .top : .bottom, endPoint: edge == .top ? .bottom : .top).ignoresSafeArea())
    }

    /// Abajo, sin el difuminado del color del fondo que iOS 26 pone alrededor de la barra de pestañas: al deslizar, lo de
    /// detrás se ve entero (Gabriel, 2026-12-29). Arriba, el contenido se desvanece solo a la altura de la hora: iOS lo hace
    /// donde hay barra de título, pero Hoy o la Biblioteca no la tienen y el texto se montaba sobre ella (capturas
    /// `menus-*`, CI 52584470318).
    @ViewBuilder func clearEdges() -> some View {
        let faded = overlay(alignment: .top) {
            Color.clear.frame(height: 0)
                .background(LinearGradient(stops: [.init(color: Palette.bg, location: 0.6), .init(color: Palette.bg.opacity(0), location: 1)],
                                           startPoint: .top, endPoint: .bottom).ignoresSafeArea(edges: .top))
                .allowsHitTesting(false).accessibilityHidden(true)
        }
        if #available(iOS 26, *) { faded.scrollEdgeEffectHidden(true, for: .bottom) } else { faded }
    }
}

extension View {
    /// Controles en Liquid Glass en iOS 26, como la barra inferior del sistema; antes de iOS 26, el relleno plano de Pulso.
    /// `tint` colorea el cristal (lo elegido, la acción principal). Solo controles: las tarjetas de contenido siguen planas,
    /// como pide Apple para el cristal.
    @ViewBuilder func glass<S: Shape>(_ fill: Color, tint: Color? = nil, in shape: S, enabled: Bool = true) -> some View {
        if #available(iOS 26, *), enabled {
            glassEffect(tint.map { Glass.regular.tint($0).interactive() } ?? Glass.regular.interactive(), in: shape)
        } else {
            background(fill).clipShape(shape)
        }
    }
}

extension View {
    /// El teclado numérico de iOS no trae «Intro»: «Listo» encima del teclado y deslizar hacia abajo lo cierran.
    func keyboardDone() -> some View {
        scrollDismissesKeyboard(.interactively).toolbar {
            ToolbarItemGroup(placement: .keyboard) {
                Spacer()
                Button("Listo") {
                    UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
                }.font(.ui(.headline, .bold))
            }
        }
        // `-focus YES` al lanzar: las capturas del CI abren el teclado en el primer campo para ver dónde queda «Listo»
        .onAppear {
            guard UserDefaults.standard.bool(forKey: "focus") else { return }
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.5) {
                let windows = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }.flatMap(\.windows)
                func first(_ v: UIView) -> UITextField? { v as? UITextField ?? v.subviews.lazy.compactMap(first).first }
                windows.reversed().lazy.compactMap { first($0) }.first?.becomeFirstResponder()
            }
        }
    }
}

/// El campo de texto de Brivel, como el de la web: fondo de la pantalla, borde y esquinas de `badge`. El del sistema, en
/// oscuro, era un rectángulo negro que no parecía de la app (Gabriel, 2026-12-31). Se toca toda la caja, no solo el texto.
private struct FieldBox: ViewModifier {
    @FocusState private var focused: Bool

    func body(content: Content) -> some View {
        let shape = RoundedRectangle(cornerRadius: Radius.badge, style: .continuous)
        content.textFieldStyle(.plain).focused($focused)
            .padding(.horizontal, Space.group).padding(.vertical, Space.row).frame(minHeight: Target.min)
            .background(Palette.bg, in: shape)
            .overlay(shape.stroke(focused ? Palette.ok : Palette.muted, lineWidth: focused ? 2 : 1))
            .contentShape(shape).onTapGesture { focused = true }
    }
}

extension View {
    func fieldBox() -> some View { modifier(FieldBox()) }
}

/// Un control con su nombre encima, como los campos de la web y las opciones de `ChipChoice`.
struct Labeled<Content: View>: View {
    let title: String
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: Space.text) {
            Text(title).font(.ui(.label, .semibold, relativeTo: .footnote)).foregroundStyle(Palette.muted).accessibilityHidden(true)
            content
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

extension View {
    /// Hoja con formulario (UX-R10i-001): con cambios sin guardar, deslizar hacia abajo ya no la cierra y se perdía lo
    /// escrito. «Cancelar» y el gesto de escape de VoiceOver preguntan antes de descartar; sin cambios, cierran sin más.
    /// El «Cancelar» de la hoja hace lo mismo: `if changed { asking = true } else { dismiss() }`.
    func keepsDraft(_ changed: Bool, asking: Binding<Bool>, dismiss: @escaping () -> Void) -> some View {
        interactiveDismissDisabled(changed)
            .accessibilityAction(.escape) { if changed { asking.wrappedValue = true } else { dismiss() } }
            .confirmationDialog("¿Descartar los cambios?", isPresented: asking, titleVisibility: .visible) {
                Button("Descartar", role: .destructive, action: dismiss)
                Button("Seguir editando", role: .cancel) {}
            }
    }
}

struct PrimaryStyle: ButtonStyle {
    var wide = false  // a todo el ancho: un .frame por fuera del botón no lo ensancha, solo lo centra
    func makeBody(configuration: Configuration) -> some View { Primary(configuration: configuration, wide: wide) }

    private struct Primary: View {
        let configuration: ButtonStyleConfiguration
        let wide: Bool
        @Environment(\.isEnabled) private var enabled
        var body: some View {
            configuration.label.font(.ui(.body, .bold)).multilineTextAlignment(.center).frame(maxWidth: wide ? .infinity : nil)
                .padding(.horizontal, Space.screenX).padding(.vertical, Space.text).frame(minHeight: 50)  // dos líneas con letra grande, sin tocar el borde
                .foregroundStyle(enabled ? Palette.onOk : Palette.muted).glass(enabled ? Palette.ok : Palette.chip, tint: enabled ? Palette.ok : nil, in: Capsule(), enabled: enabled)  // apagado, opaco: con cristal se leía lo de detrás
                .opacity(configuration.isPressed ? 0.8 : 1).scaleEffect(Motion.pressScale(configuration.isPressed)).animation(Motion.press, value: configuration.isPressed)
                .contentShape(TouchArea())
        }
    }
}

/// Lo que se puede tocar de un botón: todo él y, si es más pequeño, 44 × 44 a su alrededor, sin mover nada de sitio. La
/// llevan todos los estilos (regla `estilo-de-boton-sin-zona-de-toque-ios`): sin ella solo responde sobre el texto, y el
/// cristal de iOS 26 se ilumina al tocarlo aunque no haga nada (Nicklas, 2026-12-22).
struct TouchArea: Shape {
    func path(in rect: CGRect) -> Path {
        Path(rect.insetBy(dx: min(0, (rect.width - Target.min) / 2), dy: min(0, (rect.height - Target.min) / 2)))
    }
}

/// Una fila, un icono o una tarjeta que se pulsa, sin adornos. En lugar del estilo plano del sistema (regla `boton-plain-ios`).
struct RowStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.opacity(configuration.isPressed ? 0.6 : 1).contentShape(TouchArea())
    }
}

/// La acción menor: una cápsula pequeña. Toda acción parece un botón; el subrayado queda para los enlaces a páginas web
/// (Gabriel, 2026-12-30; regla `accion-subrayada`). `fill`: `surface` sobre una tarjeta teñida.
struct TextActionStyle: ButtonStyle {
    var color: Color = Palette.text
    var fill: Color = Palette.chip
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.ui(.secondary, .semibold)).foregroundStyle(configuration.role == .destructive ? Palette.danger : color)
            .multilineTextAlignment(.center).padding(.horizontal, Space.group).padding(.vertical, Space.text).frame(minHeight: 36).background(fill).clipShape(Capsule())
            .opacity(configuration.isPressed ? 0.6 : 1).contentShape(TouchArea())
    }
}

/// Flecha de una fila que se despliega o, con `open` nulo, chevron de una fila que abre algo.
struct RowChevron: View {
    var open: Bool? = nil
    var body: some View {
        Glyph(name: "chevron_right", size: 18, color: Palette.muted)
            .rotationEffect(.degrees(open == nil ? 0 : open! ? 270 : 90))
            .accessibilityHidden(true)
    }
}

/// El secundario es plano, igual que en Android y la web: el cristal de iOS 26 solo en lo que flota (barra de pestañas, «Listo»).
/// `fill`: `surface` sobre una tarjeta teñida, donde `chip` apenas se distingue («Tu cuerpo hoy», UX T3).
struct SecondaryStyle: ButtonStyle {
    var fill: Color = Palette.chip
    var compact = false  // en una cabecera, junto al título
    var wide = false
    func makeBody(configuration: Configuration) -> some View {
        configuration.label.font(.ui(compact ? .secondary : .body, .semibold)).multilineTextAlignment(.center).frame(maxWidth: wide ? .infinity : nil)
            .padding(.horizontal, compact ? Space.cards : Space.screenX).padding(.vertical, Space.text)
            .frame(minHeight: compact ? Target.min : Target.button)
            .foregroundStyle(Palette.text).glass(fill, in: Capsule(), enabled: false)  // relleno `chip`: el cristal es de lo que flota (R5 §P3)
            .opacity(configuration.isPressed ? 0.8 : 1).scaleEffect(Motion.pressScale(configuration.isPressed)).animation(Motion.press, value: configuration.isPressed)
            .contentShape(TouchArea())
    }
}

/// Cómo estás hoy: el color y el icono dicen bien, con cuidado o descanso; debajo, el porqué. `actions` va al final de la
/// tarjeta, a todo su ancho: el check-in de «Tu cuerpo hoy» (UX T3, R3a P1; la ranura que pide R6, no otro componente).
struct StateCard<Actions: View>: View {
    let tone: Tone
    let title: String
    let detail: [Reason]
    var source: String? = nil
    var why: [Reason] = []  // detrás de «Por qué»: lo de siempre, a un toque (Gabriel, 2026-12-29)
    @State private var open = false
    @ViewBuilder var actions: Actions

    var body: some View {
        let (bg, fg, icon): (Color, Color, String) =
            tone == .caution ? (Palette.cautionSoft, Palette.caution, "state_caution")
            : tone == .rest ? (Palette.chip, Palette.muted, "state_rest")
            : (Palette.okSoft, Palette.ok, "state_ok")
        VStack(alignment: .leading, spacing: Space.group) {
            HStack(alignment: detail.isEmpty ? .center : .top, spacing: Space.group) {
                // El icono, solo cuando algo cambia el día: con el porqué guardado basta una línea
                if why.isEmpty {
                    Glyph(name: icon, color: tone == .ok ? Palette.onOk : Palette.bg)
                        .frame(width: 44, height: 44).background(fg).clipShape(Circle()).accessibilityHidden(true)
                }
                VStack(alignment: .leading, spacing: Space.text) {
                    // fixedSize: dentro de la fila con el icono, SwiftUI dejaba el texto largo en 2 líneas con «…» (lámina cuerpo,
                    // iPhone 17, CI 48264196437)
                    TitleRow {
                        Text(title).font(.ui(.headline, .bold, relativeTo: .headline)).fixedSize(horizontal: false, vertical: true)
                    } trailing: {
                        if !why.isEmpty {
                            Button(open ? "Ocultar" : "Por qué") { withAnimation(Motion.short) { open.toggle() } }
                                .buttonStyle(TextActionStyle(fill: Palette.surface))
                                .accessibilityValue(open ? "abierto" : "cerrado")
                        }
                    }
                    if let source { Source(text: source) }
                    ForEach(Array((open ? detail + why : detail).enumerated()), id: \.offset) { _, r in ReasonRow(reason: r, color: fg) }
                }
                Spacer(minLength: 0)
            }
            actions
        }
        .padding(Space.cards)
        .background(bg)
        .clipShape(RoundedRectangle(cornerRadius: Radius.group, style: .continuous))
    }
}

/// Motivo con su etiqueta de evidencia: se toca para ver qué significa.
struct ReasonRow: View {
    let reason: Reason
    var color: Color = Palette.caution
    @State private var open = false

    var body: some View {
        HStack(alignment: .top, spacing: Space.inCard) {
            // fuera de la escala: 3 puntos bajan la marca a la altura de la primera línea
            RoundedRectangle(cornerRadius: Radius.mark).fill(color).frame(width: 3, height: 16).padding(.top, 3)  // fuera de la escala
            VStack(alignment: .leading, spacing: Space.tight) {
                Text(reason.text).font(.small).fixedSize(horizontal: false, vertical: true)
                if let tag = reason.evidence {
                    Button { open.toggle() } label: {
                        Text(tag).font(.ui(.caption, .semibold, relativeTo: .caption2)).foregroundStyle(Palette.muted)
                            .padding(.horizontal, Space.row).padding(.vertical, Space.hair)
                            .background(Palette.chip).clipShape(RoundedRectangle(cornerRadius: Radius.cell))
                    }.buttonStyle(RowStyle())  // la pastilla mide 15 puntos: RowStyle deja tocarla en 44
                    if open {
                        Secondary("\(TextsKt.EVIDENCE_MEANING[tag] ?? "") Fuentes en la documentación del motor.")
                    }
                }
            }
        }
    }
}

/// La cabecera de toda tarjeta de sesión: icono, deporte, «Hecha» y minutos. La usan lo planificado y lo hecho fuera del plan.
struct CardHead: View {
    let sport: String
    let label: String
    let done: Bool
    let minutes: Int32
    let check: Bool
    var title: String? = nil  // en Hoy, el nombre de la sesión: el deporte ya lo dice el icono (Gabriel, 2026-12-29)
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        // Con letra de accesibilidad el nombre va en su fila, para que los minutos no lo aplasten
        if let title, typeSize.isAccessibilitySize { Text(title).font(.cardTitle).accessibilityAddTraits(.isHeader) }
        HStack(spacing: Space.inCard) {
            SportBadge(sport: sport)
            if let title, !typeSize.isAccessibilitySize {
                Text(title).font(.cardTitle).fixedSize(horizontal: false, vertical: true).accessibilityAddTraits(.isHeader)
            } else {
                Text(label).font(.ui(.label, .semibold, relativeTo: .footnote)).foregroundStyle(Palette.muted)
            }
            Spacer(minLength: 0)
            if done {
                if check { Glyph(name: "check", size: 18, color: Palette.ok) }
                Text("Hecha").font(.ui(.label, .bold, relativeTo: .footnote)).foregroundStyle(Palette.ok)
            }
            (Text("\(minutes)").font(.num(.m, .semibold, relativeTo: .title2))
                + Text(" min").font(.mono(.label, relativeTo: .footnote)).foregroundColor(Palette.muted))
        }
    }
}

/// Abre el detalle de una actividad hecha, en su hoja: un control de 44 pt con su flecha, el mismo en todas las pantallas.
struct OpenActivity: View {
    let id: String
    let title: String
    var label = "Ver la actividad"
    @State private var open = false

    var body: some View {
        Button { open = true } label: {
            HStack(spacing: Space.hair) { Text(label); Glyph(name: "chevron_right", size: 18, color: Palette.ok).accessibilityHidden(true) }
                .frame(minHeight: 44)
        }
        .buttonStyle(TextActionStyle())
        .accessibilityLabel("Ver la actividad: \(title)")
        .sheet(isPresented: $open) { ActivitySheet(id: id) }
    }
}

/// Lo hecho que no cuenta por ninguna sesión del plan, con la misma tarjeta que una sesión planificada y hecha (mismo icono,
/// título, cifras, «Hecha» y subtítulo): como mucho cambia una palabra del subtítulo («Fuera del plan»). `compact`: la de Hoy.
struct DoneCard: View {
    let activity: DoneActivity
    var compact = false

    var body: some View {
        Module(accent: Palette.ok) {
            CardHead(sport: activity.sport, label: sportLabel(activity.sport), done: true, minutes: activity.minutes, check: !compact, title: compact ? activity.title : nil)
            Text(activity.title).font(.cardTitle)
            if compact {
                Secondary(activity.detail ?? "")
            } else if let detail = activity.detail {
                Text(detail).font(.mono(.title, .semibold, relativeTo: .title3))
                    .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, Space.screenY).padding(.vertical, Space.group)
                    .background(Palette.bg).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
            }
            if let subtitle = activity.subtitle { Secondary(subtitle) }
            if let id = activity.id { OpenActivity(id: id, title: activity.title, label: compact ? "Detalles" : "Ver la actividad") }
        }
    }
}

/// Una sesión: deporte y duración, nombre llano, cómo saber si vas bien y sus pasos con su zona; el nombre técnico al tocar.
struct SessionCard<Actions: View>: View {
    let item: PlanItem
    let done: Bool
    @ViewBuilder var actions: Actions
    @State private var details = false

    var body: some View {
        Module(accent: done ? Palette.ok : nil) {
            CardHead(sport: item.sport, label: item.chosen ? "\(sportLabel(item.sport)) · elegida por ti" : sportLabel(item.sport),
                     done: done, minutes: item.doneMin?.int32Value ?? item.durationMin, check: true)
            Text(item.title).font(.cardTitle)
            // La cifra manda (2026-11-18): ritmo, vatios o pulso en grande; sin datos aún, cómo saber si vas bien
            if let actual = item.doneDetail {
                // Hecha con una actividad: sus datos mandan; lo planificado queda debajo, en pequeño
                VStack(alignment: .leading, spacing: Space.hair) {
                    Text(actual).font(.mono(.title, .semibold, relativeTo: .title3))
                    Secondary("Planificado: \(item.durationMin) min" + (item.target.map { " a \($0)" } ?? ""))
                }
                .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, Space.screenY).padding(.vertical, Space.group)
                .background(Palette.bg).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
            } else if let target = item.target {
                VStack(alignment: .leading, spacing: Space.hair) {
                    Text(target).font(.num(.l, .semibold, relativeTo: .title)).lineLimit(1).minimumScaleFactor(0.6)
                    if let note = item.targetNote { Text(note).font(.ui(.body, .bold, relativeTo: .subheadline)) }
                }
                .frame(maxWidth: .infinity, alignment: .leading).padding(.horizontal, Space.screenY).padding(.vertical, Space.group)
                .background(Palette.bg).clipShape(RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
            } else {
                Secondary(item.hint)
            }
            if let note = item.doneNote { Secondary(note) }
            if let id = item.doneId { OpenActivity(id: id, title: item.title) }
            ForEach(Array(item.steps.enumerated()), id: \.offset) { _, s in
                HStack(spacing: Space.inCard) {
                    ZoneChip(zone: s.intensityZone)
                    VStack(alignment: .leading, spacing: 0) {
                        Text(s.name.prefix(1).uppercased() + s.name.dropFirst()).font(.ui(.body, .semibold, relativeTo: .subheadline))
                        if let target = s.target { Text(target).font(.mono(.caption, relativeTo: .caption)).foregroundStyle(Palette.muted) }
                        if item.testKind != nil, let detail = s.detail { Secondary(detail) }  // en un test, cómo se hace cada tramo
                    }
                    Spacer()
                    Text(s.lengthText)
                        .font(.mono(.secondary, relativeTo: .subheadline)).foregroundStyle(Palette.muted)
                }
            }
            ForEach(item.exercises, id: \.self) { Text($0).font(.body15) }
            actions
            Button(details ? "Menos detalles" : "Más detalles") { details.toggle() }.font(.ui(.label, .bold, relativeTo: .footnote))
                .buttonStyle(TextActionStyle())  // verde y subrayado, como en Android y la web: lo que se pulsa se distingue
            if details {
                Secondary("Nombre técnico: \(item.technicalName)")
                if let notes = item.notes { Secondary(notes) }
            }
        }
    }
}

/// La semana en círculos: relleno si entrenaste, anillo de color hoy.
struct WeekDots: View {
    let days: [WeekDot]
    var body: some View {
        HStack {
            ForEach(Array(days.enumerated()), id: \.offset) { i, d in
                if i > 0 { Spacer(minLength: 0) }
                VStack(spacing: Space.text) {
                    ZStack {
                        Circle().fill(d.done ? Palette.ok : Color.clear)
                        Circle().stroke(d.isToday ? Palette.ok : Palette.chip, lineWidth: 2)
                        if d.planned && !d.done { Circle().fill(Palette.muted).frame(width: 6, height: 6) }
                    }.frame(width: 34, height: 34)
                    Text(d.letter).font(.ui(.caption, .semibold, relativeTo: .caption)).foregroundStyle(Palette.muted)
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("\(d.letter): \(d.done ? "hecho" : d.planned ? "planificado" : "libre")")
            }
        }
    }
}

/// Un valor frente a tu rango: banda verde = tu rango, marca = el valor (ámbar si se sale hacia el lado malo).
struct RangeBar: View {
    let value: Double, low: Double, high: Double, domainMin: Double, domainMax: Double, good: Bool
    var body: some View {
        GeometryReader { geo in
            let span = domainMax - domainMin > 0 ? domainMax - domainMin : 1
            let f = { (v: Double) in CGFloat(min(max((v - domainMin) / span, 0), 1)) * geo.size.width }
            ZStack(alignment: .leading) {
                Capsule().fill(Palette.chip).frame(height: 8)
                Capsule().fill(Palette.band).frame(width: f(high) - f(low), height: 8).offset(x: f(low))
                RoundedRectangle(cornerRadius: Radius.mark).fill(good ? Palette.ok : Palette.caution).frame(width: 4, height: 16).offset(x: f(value) - 2)
            }.frame(height: 16)
        }.frame(height: 16)
    }
}

/// Barra de progreso fina hacia un objetivo (minutos OMS).
struct ProgressLine: View {
    let fraction: Double
    var body: some View {
        GeometryReader { geo in
            ZStack(alignment: .leading) {
                Capsule().fill(Palette.chip)
                Capsule().fill(Palette.ok).frame(width: geo.size.width * min(max(fraction, 0), 1))
            }
        }.frame(height: 6)
    }
}

/// Opciones cortas (de 2 a 8) en cápsulas, como en Android y la web; las listas largas (zona, material, tipo) siguen en menú.
struct ChipChoice<T: Hashable>: View {
    let title: String
    let options: [(T, String)]
    @Binding var selection: T

    var body: some View {
        VStack(alignment: .leading, spacing: Space.text) {
            Text(title).font(.ui(.label, .semibold, relativeTo: .footnote)).foregroundStyle(Palette.muted)
            Flow(spacing: Space.row) {
                ForEach(options.indices, id: \.self) { i in
                    Chip(label: options[i].1, selected: selection == options[i].0) { selection = options[i].0 }
                }
            }
        }.frame(maxWidth: .infinity, alignment: .leading)
    }
}

struct Chip: View {
    let label: String
    let selected: Bool
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(label).font(.ui(.secondary, .semibold, relativeTo: .subheadline)).padding(.horizontal, Space.cards).padding(.vertical, Space.row)
                .foregroundStyle(Palette.text)  // verde sobre verde suave daba 4,4:1: el borde verde marca la elección
                .glass(selected ? Palette.okSoft : Palette.chip, tint: selected ? Palette.okSoft : nil, in: Capsule())
                .overlay(Capsule().stroke(selected ? Palette.ok : .clear, lineWidth: 1.5))
        }.buttonStyle(RowStyle())
    }
}

/// De dónde sale un dato («Garmin Forerunner 965»): las normas de marca de Garmin lo piden bajo el título, siempre a la vista.
struct Source: View {
    let text: String
    var body: some View { Text(text).font(.caption12).foregroundStyle(Palette.muted) }
}

/// Una parte en una línea, como «La más cerca» de Progreso: al tocarla, su misma tarjeta se abre y lo enseña dentro. Antes
/// salía en un bloque suelto debajo y no se veía de qué era (Gabriel, 2026-12-31).
struct Fold<Content: View>: View {
    let title: String
    let line: String?
    @ViewBuilder var content: Content
    @State private var open: Bool

    init(title: String, line: String?, startOpen: Bool = false, @ViewBuilder content: () -> Content) {
        self.title = title
        self.line = line
        self.content = content()
        _open = State(initialValue: startOpen)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button { withAnimation(Motion.short) { open.toggle() } } label: {
                HStack {
                    VStack(alignment: .leading, spacing: Space.hair) {
                        Text(title).font(.section).foregroundStyle(Palette.text)
                        if let line { Secondary(line) }
                    }.multilineTextAlignment(.leading).frame(maxWidth: .infinity, alignment: .leading)
                    RowChevron(open: open)
                }.padding(Space.screenX).contentShape(Rectangle())
            }.buttonStyle(RowStyle()).accessibilityValue(open ? "abierto" : "cerrado")
            if open {
                VStack(alignment: .leading, spacing: Space.cards) { content }.environment(\.inCard, true)
                    .padding(.horizontal, Space.screenX).padding(.bottom, Space.screenX)
            }
        }
        .background(Palette.surface).clipShape(RoundedRectangle(cornerRadius: Radius.card, style: .continuous))
    }
}

/// Lista de opciones con ✓ (una o varias): lo elegido se ve sin depender del color.
struct CheckList: View {
    let options: [(String, String, String?)]
    let selected: [String]
    let onToggle: (String) -> Void
    @Environment(\.inCard) private var inCard

    var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(options.enumerated()), id: \.offset) { i, o in
                if i > 0 { Divider() }
                let on = selected.contains(o.0)
                Button { onToggle(o.0) } label: {
                    HStack {
                        VStack(alignment: .leading, spacing: Space.hair) {
                            Text(o.1).font(.ui(.body, on ? .bold : .regular)).foregroundStyle(Palette.text)
                            if let hint = o.2 { Secondary(hint) }
                        }.frame(maxWidth: .infinity, alignment: .leading)
                        if on { Glyph(name: "check", size: 22, color: Palette.ok).accessibilityHidden(true) }
                    }.padding(.horizontal, inCard ? 0 : Space.screenY).frame(minHeight: 52).contentShape(Rectangle())
                }.buttonStyle(RowStyle()).accessibilityAddTraits(on ? .isSelected : [])
            }
        }
        .background(inCard ? Color.clear : Palette.surface).clipShape(RoundedRectangle(cornerRadius: inCard ? 0 : Radius.group, style: .continuous))
    }
}

/// Una pantalla propia dentro de una pestaña: título una vez, arriba, con «‹» para volver.
struct SubScreen<Content: View>: View {
    let title: String
    let back: () -> Void
    @ViewBuilder var content: Content

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: Space.cards) {
                ScreenTitle(text: title, leading: { BackButton(label: "Volver", action: back) }, trailing: { EmptyView() })
                content
            }.padding(.horizontal, Space.screenX).padding(.vertical, Space.screenY)
        }.background(Palette.bg)
        .keyboardDone()  // Tu semana y Tus medidas tienen cifras: sin esto, el teclado numérico no se cerraba
        .accessibilityAction(.escape, back)  // el gesto de escape de VoiceOver (Z con dos dedos) vuelve, como «‹» (UX-R10i-017)
    }
}

/// «‹ Hoy» (UX T3, R3a P2): lo abierto desde un widget de Hoy vuelve a Hoy en un paso (regla K9 de R2), hasta que haya
/// pila de navegación (UX-R10i-017).
struct BackToToday: View {
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            HStack(spacing: Space.hair) {
                Glyph(name: "chevron_left", size: 24).accessibilityHidden(true)
                Text("Hoy").font(.ui(.body, .semibold))
            }
            .fixedSize()  // la barra de iOS 26 lo encogía al círculo de la flecha y partía «Hoy» en dos líneas (Nicklas, 2026-12-22)
            .padding(.trailing, Space.text).frame(minHeight: 44).contentShape(Rectangle())
        }
        .buttonStyle(RowStyle()).accessibilityLabel("Volver a Hoy")
    }
}

extension View {
    /// Abierta desde un widget de Hoy dentro de una pila (Ajustes › Apple Salud): «‹ Hoy» en lugar del atrás del sistema,
    /// que volvería a Ajustes (R3a P2). Sin `back`, la pantalla queda como siempre.
    @ViewBuilder func todayBack(_ back: (() -> Void)?) -> some View {
        if let back {
            navigationBarBackButtonHidden(true)
                .toolbar { ToolbarItem(placement: .topBarLeading) { BackToToday(action: back) } }
                .accessibilityAction(.escape, back)
        } else {
            self
        }
    }
}

/// Una tarjeta que invita a algo, con su acción y, si se puede, «Cerrar» (Callout de R6, como en ProfileParts.tsx;
/// decisión 7 del director: una sola invitación a conectar por pantalla, que se puede cerrar). Servirá también para los
/// vacíos de Progreso (R3c P4).
struct Callout: View {
    let title: String
    let text: String
    let action: String
    let onAction: () -> Void
    var onClose: (() -> Void)? = nil
    var closeText = "Cerrar"

    var body: some View {
        Module {
            Text(title).font(.section).accessibilityAddTraits(.isHeader)
            Secondary(text)
            FitRow(spacing: Space.cards) {
                Button(action, action: onAction).buttonStyle(SecondaryStyle())
                if let onClose {
                    Button(closeText, action: onClose).buttonStyle(SecondaryStyle())
                }
            }
        }
        .accessibilityElement(children: .contain).accessibilityLabel(title)
    }
}

/// Una fila que abre su propia pantalla: título, valor y ›.
struct RowButton: View {
    let title: String
    let value: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Module {
                HStack {
                    VStack(alignment: .leading, spacing: Space.hair) {
                        Text(title).font(.section).foregroundStyle(Palette.text)
                        Secondary(value)
                    }.frame(maxWidth: .infinity, alignment: .leading)
                    RowChevron()
                }
            }
        }.buttonStyle(RowStyle())
    }
}
