import SwiftUI
import Combine

// El aviso común de iOS (UX T2; decisión 1 del director del 2026-12-05, R4 P-01), como Notice.tsx en la web y el Snackbar
// en Android: uno solo para todo lo que se dice tras una acción. Dura 10 s con «Deshacer» y 4 s sin él, sin contar mientras
// VoiceOver o el teclado están dentro; con VoiceOver o Control por botón, el de «Deshacer» no se va solo y lo cierra la
// siguiente acción (WCAG 2.2.1). Toda acción con «Deshacer» tiene además su camino fijo en la pantalla, sin prisa.

/// Lo que dice el aviso. `undo`: la acción se puede deshacer y lleva «Deshacer» (lo decide el núcleo con `undoText`).
struct Notice: Equatable {
    let id = UUID()  // el mismo texto dos veces seguidas es otro aviso y vuelve a contar
    let text: String
    var undo = false
    /// Otra acción del aviso (T6 P8: «Unirlo»): su nombre y qué hace. Como «Deshacer», hace que dure 10 s.
    var action: (title: String, run: () -> Void)?
    var hasAction: Bool { undo || action != nil }

    static func == (a: Notice, b: Notice) -> Bool { a.id == b.id }
}

/// El aviso va en su propia ventana, encima de las hojas y de la fuerza a pantalla completa (crítica de R10i a R4 P-01):
/// cerrar una hoja no lo toca. Fuera del aviso, los toques pasan a la app.
final class NoticeWindow: UIWindow {
    private static var current: NoticeWindow?
    var area = CGRect.zero  // dónde está el aviso, en puntos de la ventana; vacío si no hay
    private var shown: AnyCancellable?  // sin aviso, la ventana se esconde: VoiceOver y los toques solo encuentran la app

    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        area.contains(point) ? super.hitTest(point, with: event) : nil
    }

    /// Una vez, al abrir la app: la ventana del aviso encima de la de la app, en su misma escena. No pasa a ser la ventana
    /// principal (`makeKey`): el teclado sigue en la app.
    static func install(_ model: AppModel) {
        guard current == nil, let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene }).first else { return }
        let window = NoticeWindow(windowScene: scene)
        let host = UIHostingController(rootView: NoticeView(model: model, window: window))
        host.view.backgroundColor = .clear
        window.rootViewController = host
        window.windowLevel = UIWindow.Level(rawValue: UIWindow.Level.normal.rawValue + 1)
        window.shown = model.$notice.map { $0 == nil }.removeDuplicates().sink { [weak window] hidden in window?.isHidden = hidden }
        current = window
    }
}

/// Abajo, centrado y por encima de la barra de pestañas y de la del descanso: fondo `text`, texto `bg`, radio 14 y alto
/// mínimo 48; «Deshacer» en `inverseOk`, negrita y subrayado (no solo por el color, R9), de 44 × 44 o más.
private struct NoticeView: View {
    @ObservedObject var model: AppModel
    weak var window: NoticeWindow?
    private enum Part { case text, undo }
    @AccessibilityFocusState private var spoken: Part?  // VoiceOver dentro del aviso
    @FocusState private var typed: Bool  // el teclado (Acceso total con teclado) en «Deshacer»
    @Environment(\.dynamicTypeSize) private var textSize

    var body: some View {
        VStack {
            Spacer()
            if let notice = model.notice {
                // Con letra de accesibilidad, «Deshacer» baja debajo del texto: en fila se partía en «Desha / cer» (iPhone SE,
                // captura aviso del CI 48122919487). AnyLayout conserva el foco de VoiceOver al cambiar de una a otra
                let layout = textSize.isAccessibilitySize ? AnyLayout(VStackLayout(alignment: .leading, spacing: 0)) : AnyLayout(HStackLayout(spacing: Space.row))
                layout {
                    Text(notice.text).font(.small).foregroundStyle(Palette.bg)
                        .frame(maxWidth: .infinity, alignment: .leading).padding(.vertical, Space.inCard)
                        .accessibilityFocused($spoken, equals: .text)
                    if notice.undo || notice.action != nil {
                        Button { if let action = notice.action { model.notice = nil; action.run() } else { model.undo() } } label: {
                            Text(notice.action?.title ?? "Deshacer").font(.ui(.secondary, .bold, relativeTo: .subheadline)).fixedSize()
                                .padding(.horizontal, Space.inCard).frame(minWidth: 44, minHeight: 44).contentShape(Rectangle())
                        }
                        .buttonStyle(TextActionStyle(color: Palette.inverseOk))
                        .accessibilityFocused($spoken, equals: .undo).focused($typed)
                    }
                }
                .padding(.leading, Space.screenY).padding(.trailing, Space.text).padding(.vertical, Space.hair).frame(minHeight: 48)
                .background(Palette.text, in: RoundedRectangle(cornerRadius: Radius.inset, style: .continuous))
                .onGeometryChange(for: CGRect.self) { $0.frame(in: .global) } action: { window?.area = $0 }
                .onDisappear { window?.area = .zero }
                .frame(maxWidth: 528)
                // Con el foco dentro no cuenta; al salir, vuelve a contar el tiempo entero
                .task(id: "\(notice.id) \(spoken != nil || typed)") {
                    guard spoken == nil, !typed else { return }
                    if notice.hasAction && (UIAccessibility.isVoiceOverRunning || UIAccessibility.isSwitchControlRunning) { return }
                    try? await Task.sleep(for: .seconds(notice.hasAction ? 10 : 4))
                    if !Task.isCancelled && model.notice?.id == notice.id { model.notice = nil }
                }
            }
        }
        // Encima de la barra de pestañas (49 puntos; la de iOS 26 flota algo más arriba), de la del descanso (unos 70) y
        // de la barra de acción de la sesión de fuerza, que dice lo que mide (`bottomBar`)
        .padding(.horizontal, Space.screenY).padding(.bottom, 72 + model.bottomBar)  // fuera de la escala: la altura de esas barras
    }
}
