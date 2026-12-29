import XCTest

/// Toca los botones como una persona, también por sus bordes: una captura no dice si un botón responde. Nació del vídeo de
/// Nicklas (2026-12-22): «Responder 3 preguntas» se iluminaba, pero solo respondía sobre el texto. Lo lanza el trabajo
/// `ios` del CI con un perfil que entrena fuerza hoy.
final class ToquesTests: XCTestCase {
    private var app: XCUIApplication!

    override func setUp() {
        continueAfterFailure = false
        app = XCUIApplication(bundleIdentifier: "app.brivel")
        app.launchArguments = ["-tab", "0"]
        app.launch()
    }

    /// Toca a 12 puntos del borde izquierdo o del derecho, fuera del texto.
    private func tocarBorde(_ nombre: String, derecho: Bool) {
        let boton = app.buttons[nombre].firstMatch
        XCTAssertTrue(boton.waitForExistence(timeout: 30), "No está el botón «\(nombre)»")
        XCTAssertGreaterThan(boton.frame.width, 150, "«\(nombre)» es muy estrecho: el borde caería sobre el texto")
        boton.coordinate(withNormalizedOffset: CGVector(dx: derecho ? 1 : 0, dy: 0.5))
            .withOffset(CGVector(dx: derecho ? -12 : 12, dy: 0)).tap()
    }

    private func foto(_ nombre: String) {
        let a = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        a.name = nombre
        a.lifetime = .keepAlways
        add(a)
    }

    func testSecundarioRespondePorElBorde() {
        tocarBorde("Responder 3 preguntas", derecho: true)
        XCTAssertTrue(app.buttons["Ajustar hoy"].waitForExistence(timeout: 10), "Tocarlo por el borde no abrió las preguntas")
    }

    func testPrincipalRespondePorElBorde() {
        tocarBorde("Empezar", derecho: false)
        XCTAssertTrue(app.buttons["Empezar"].firstMatch.waitForNonExistence(timeout: 10), "Tocarlo por el borde no abrió la sesión")
    }

    /// «‹ Hoy» cabe entero en la barra: salía encogido al círculo de la flecha, con «H» y «oy» en dos líneas.
    func testVolverAHoyCabeEnLaBarra() {
        let conectar = app.buttons["Conectar"].firstMatch
        XCTAssertTrue(conectar.waitForExistence(timeout: 30), "No está «Conectar» de «¿Tienes reloj?»")
        if !conectar.isHittable { app.swipeUp() }
        conectar.tap()
        let volver = app.buttons["Volver a Hoy"].firstMatch
        XCTAssertTrue(volver.waitForExistence(timeout: 10), "No se abrió Apple Salud con su «‹ Hoy»")
        foto("volver-a-hoy")
        XCTAssertGreaterThan(volver.frame.width, 55, "«‹ Hoy» no cabe: \(volver.frame)")
        volver.tap()
        XCTAssertTrue(app.buttons["Responder 3 preguntas"].firstMatch.waitForExistence(timeout: 10), "«‹ Hoy» no volvió a Hoy")
    }
}
