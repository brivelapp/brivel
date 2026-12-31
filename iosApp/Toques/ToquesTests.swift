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

    /// El botón, a la vista: por encima de la barra de pestañas, que taparía el toque.
    private func aLaVista(_ nombre: String) -> XCUIElement {
        let boton = app.buttons[nombre].firstMatch
        XCTAssertTrue(boton.waitForExistence(timeout: 30), "No está el botón «\(nombre)»")
        for _ in 0..<6 where boton.frame.maxY > app.frame.height - 120 {
            let medio = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.6))
            medio.press(forDuration: 0.05, thenDragTo: medio.withOffset(CGVector(dx: 0, dy: -200)))
        }
        XCTAssertLessThan(boton.frame.maxY, app.frame.height - 100, "«\(nombre)» no sube a la vista")
        return boton
    }

    /// Toca a 12 puntos del borde izquierdo o del derecho, fuera del texto.
    private func tocarBorde(_ nombre: String, derecho: Bool) {
        let boton = aLaVista(nombre)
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
        tocarBorde("¿Cómo has dormido? 3 preguntas", derecho: true)
        XCTAssertTrue(app.buttons["Ajustar hoy"].waitForExistence(timeout: 10), "Tocarlo por el borde no abrió las preguntas")
    }

    /// La auditoría de accesibilidad de Apple en cada pestaña: nombres para VoiceOver, zonas de toque, texto que se corta y
    /// contraste. Falla con las tres primeras, limpias desde el 2026-12-31. El contraste solo se apunta («AUDITORIA …» en el
    /// registro): da por malos textos que miden más de 4,5:1; los colores se comprueban en web/e2e/accesible.spec.ts.
    /// Tipo a tipo: toda junta no acababa a tiempo en el simulador del CI (52850848854), y sin acabar no dice nada.
    func testAuditoriaDeAccesibilidad() {
        let tipos: [(String, XCUIAccessibilityAuditType)] = [("nombre", .sufficientElementDescription), ("toque", .hitRegion),
                                                             ("cortado", .textClipped), ("contraste", .contrast)]
        var fallos: [String] = []
        for pestana in ["Hoy", "Calendario", "Entrenar", "Progreso", "Perfil"] {
            app.tabBars.buttons[pestana].firstMatch.tap()
            for (nombre, tipo) in tipos {
                do {
                    try app.performAccessibilityAudit(for: tipo) { h in
                        let hallazgo = "\(pestana) · \(nombre): \(h.compactDescription) · \(h.element?.label ?? "sin elemento")"
                        print("AUDITORIA \(hallazgo)")
                        if tipo != .contrast { fallos.append(hallazgo) }
                        return true
                    }
                    print("AUDITORIA \(pestana) · \(nombre): terminada")
                } catch {
                    print("AUDITORIA \(pestana) · \(nombre): sin terminar (\(error.localizedDescription))")
                }
            }
        }
        XCTAssertEqual(fallos, [])
    }

    /// Lo que se abre al tocar sale junto a lo tocado, antes de lo siguiente (Gabriel, 2026-12-31: el formulario de «Preparar una
    /// carrera» salía tres tarjetas más abajo). Como web/e2e/aparece.spec.ts y ApareceTest en Android.
    func testLoQueSeAbreSaleEnSuSitio() {
        app.tabBars.buttons["Perfil"].firstMatch.tap()
        func boton(_ empieza: String) -> XCUIElement { app.buttons.matching(NSPredicate(format: "label BEGINSWITH %@", empieza)).firstMatch }
        XCTAssertTrue(boton("Deportes").waitForExistence(timeout: 10), "No está «Deportes» en Perfil")
        boton("Deportes").tap()
        XCTAssertTrue(boton("Bici").waitForExistence(timeout: 10), "«Deportes» no se abre")
        XCTAssertGreaterThan(boton("Bici").frame.minY, boton("Deportes").frame.minY)
        XCTAssertLessThan(boton("Bici").frame.maxY, boton("Tu semana").frame.minY, "Las opciones de «Deportes» salen después de «Tu semana»")
        foto("abierto-perfil")
        app.tabBars.buttons["Progreso"].firstMatch.tap()
        XCTAssertTrue(boton("Medallas").waitForExistence(timeout: 10))
        boton("Medallas, La más cerca").tap()
        XCTAssertTrue(app.staticTexts["La más cerca"].waitForExistence(timeout: 10), "«Medallas» no se abre")
        foto("abierto-medallas")
    }

    func testPrincipalRespondePorElBorde() {
        tocarBorde("Entrenar ahora", derecho: false)
        XCTAssertTrue(app.buttons["Sesión"].waitForExistence(timeout: 10), "Tocarlo por el borde no abrió la sesión de fuerza")
        // Sin apuntar nada, «Terminar» sale sin preguntar y Hoy sigue igual
        app.buttons["Terminar"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Entrenar ahora"].waitForExistence(timeout: 10), "«Terminar» no volvió a Hoy")
    }

    /// La sesión de fuerza entera (Nicklas, 2026-12-22): entrenar, dejarla a medias, y darla por terminada desde Hoy. La Y,
    /// para que vaya de las últimas: deja hecha la fuerza de hoy.
    func testYFuerzaAMediasYDadaPorTerminada() {
        aLaVista("Ya la he hecho").tap()
        XCTAssertTrue(app.buttons["Guardar tal cual"].waitForExistence(timeout: 10), "«Ya la he hecho» no abrió la lista")
        foto("fuerza-despues")
        app.buttons["Cancelar"].firstMatch.tap()
        aLaVista("Entrenar ahora").tap()
        XCTAssertTrue(app.buttons["Serie hecha"].waitForExistence(timeout: 10), "No se abrió la sesión")
        app.buttons["Serie hecha"].tap()
        XCTAssertTrue(app.staticTexts.matching(NSPredicate(format: "label BEGINSWITH %@", "Entrenando")).firstMatch.waitForExistence(timeout: 15))
        foto("fuerza-durante")
        app.buttons["Terminar"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Seguir más tarde"].waitForExistence(timeout: 10), "«Terminar» a medias no preguntó")
        XCTAssertFalse(app.buttons["Deshacer"].exists, "El aviso de la serie tapa la hoja")
        sleep(1)
        foto("fuerza-terminar")
        app.buttons["Seguir más tarde"].tap()
        let fin = aLaVista("Darla por terminada")
        foto("fuerza-a-medias")
        fin.tap()
        XCTAssertTrue(app.buttons["Ver las series"].waitForExistence(timeout: 10), "La fuerza no quedó hecha")
    }

    /// «‹ Hoy» cabe entero en la barra: salía encogido al círculo de la flecha, con «H» y «oy» en dos líneas.
    func testVolverAHoyCabeEnLaBarra() {
        aLaVista("Conectar").tap()  // el de «¿Tienes reloj?»
        let volver = app.buttons["Volver a Hoy"].firstMatch
        XCTAssertTrue(volver.waitForExistence(timeout: 10), "No se abrió Apple Salud con su «‹ Hoy»")
        foto("volver-a-hoy")
        XCTAssertGreaterThan(volver.frame.width, 50, "«‹ Hoy» no cabe: \(volver.frame)")
        volver.tap()
        XCTAssertTrue(app.buttons["¿Cómo has dormido? 3 preguntas"].firstMatch.waitForExistence(timeout: 10), "«‹ Hoy» no volvió a Hoy")
    }

    /// Hoy (Gabriel, 2026-12-29): una línea arriba y el porqué a un toque.
    func testPorQueSeAbreYSeCierra() {
        aLaVista("Por qué").tap()
        XCTAssertTrue(app.buttons["Ocultar"].waitForExistence(timeout: 10), "«Por qué» no se abrió")
        foto("hoy-por-que")
        app.buttons["Ocultar"].tap()
        XCTAssertTrue(app.buttons["Por qué"].waitForExistence(timeout: 10), "«Ocultar» no lo cerró")
    }

    /// La ficha y el detalle, abiertos con el dedo: con argumentos al arrancar, SwiftUI a veces no los abría y las capturas
    /// salían con la lista (CI 52323337254). La Z, para que vaya la última: importa una actividad que cambia lo que toca hoy.
    func testZLaFichaYLaActividadSeAbrenConElDedo() {
        func abrir(_ args: [String], fila: String, espera: XCUIElementQuery, _ dentro: String, _ nombre: String) {
            app.terminate()
            app.launchArguments = args
            app.launch()
            let boton = app.buttons.matching(NSPredicate(format: "label CONTAINS %@", fila)).firstMatch
            XCTAssertTrue(boton.waitForExistence(timeout: 30), "No está la fila «\(fila)»")
            boton.tap()
            XCTAssertTrue(espera[dentro].waitForExistence(timeout: 10), "«\(fila)» no se abrió")
            foto(nombre)
        }
        abrir(["-tab", "2", "-page", "library"], fila: "Sentadilla copa", espera: app.buttons, "Cerrar", "ficha")
        let volcado = app.staticTexts.matching(NSPredicate(format: "label CONTAINS %@", "ExerciseCard(")).firstMatch
        XCTAssertFalse(volcado.exists, "La ficha enseña el texto interno de Kotlin en vez de la descripción")
        app.terminate()
        app.launchArguments = ["-tab", "2", "-page", "activities", "-activity", "YES"]  // importa la de ejemplo
        app.launch()
        sleep(6)
        abrir(["-tab", "2", "-page", "activities"], fila: "Bici", espera: app.staticTexts, "Vueltas", "actividad")
    }

    /// Capturas a medio deslizar: los menús flotan sin franja del color del fondo. Las demás capturas del CI no deslizan.
    func testMenusFlotanAlDeslizar() {
        func deslizar(_ nombre: String) {
            let medio = app.coordinate(withNormalizedOffset: CGVector(dx: 0.5, dy: 0.7))
            medio.press(forDuration: 0.05, thenDragTo: medio.withOffset(CGVector(dx: 0, dy: -230)))
            sleep(2)
            foto(nombre)
        }
        XCTAssertTrue(app.buttons["¿Cómo has dormido? 3 preguntas"].firstMatch.waitForExistence(timeout: 30))
        deslizar("menus-hoy")
        for (nombre, args) in [("menus-biblioteca", ["-tab", "2", "-page", "library"]), ("menus-ajustes", ["-tab", "4", "-settings", "YES"]),
                               ("menus-fuerza", ["-tab", "0", "-strength", "auto"]),
                               ("menus-objetivo", ["-step", "1", "-brivel.data", "{}"]), ("menus-aviso-salud", ["-step", "7", "-brivel.data", "{}"])] {
            app.terminate()
            app.launchArguments = args
            app.launch()
            sleep(5)
            deslizar(nombre)
        }
    }
}
