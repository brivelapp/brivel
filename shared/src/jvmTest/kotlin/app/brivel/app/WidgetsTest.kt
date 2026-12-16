package app.brivel.app

import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Hoy a gusto de cada uno: widgets que se añaden, se quitan, se ordenan y son medios o anchos, guardados en el dispositivo. */
class WidgetsTest {
    private val today = LocalDate(2026, 11, 23)
    private val profile = UserProfile(birthYear = 1990, level = "intermediate", strength = "gym",
        cardio = listOf("running"), days = mapOf("MON" to 45, "WED" to 45, "SAT" to 60))

    private fun app(store: KeyValueStore = MemoryStore()) = BrivelApp(store, MemoryStore(), { today }).apply {
        if (needsOnboarding) { saveProfile(profile); setGoal(GoalKind.FITNESS) }
    }

    @Test fun `los anuncios de Editar Hoy salen de la lista guardada`() {
        val a = app()
        a.addWidget("sleep", wide = false)
        a.addWidget("hrv", wide = false)
        assertEquals("Sueño, ahora 1.º de 3", a.widgetPositionAnnouncement("sleep", 0))
        assertEquals("Sueño, ahora 3.º de 3", a.widgetPositionAnnouncement("sleep", 99))
        assertTrue(a.widgetPickedAnnouncement("sleep").startsWith("Sueño cogido, 2.º de 3."))
    }

    @Test fun `de serie la semana ancha, y las preguntas ya no son widget (R3a P1)`() {
        assertEquals(DEFAULT_WIDGETS, app().widgetSlots)
        assertEquals(listOf("week" to true), app().todayWidgets().map { it.key to it.wide })
        assertTrue(WIDGETS.none { it.first == "readiness" })  // viven en «Tu cuerpo hoy»
        // Quien lo tenía puesto lo pierde sin romper Hoy
        val store = MemoryStore().apply { write("brivel.widgets.today", """[{"key":"readiness","wide":true},{"key":"week","wide":true}]""") }
        assertEquals(listOf(WidgetSlot("week", true)), app(store).widgetSlots)
    }

    @Test fun `se añaden y se ordenan y cambian de tamaño y se quitan en este dispositivo`() {
        val store = MemoryStore()
        val a = app(store)
        a.addWidget("sleep", wide = false)
        a.addWidget("hrv", wide = false)
        a.addWidget("sleep", wide = true)  // ya está: no se duplica ni cambia
        assertFailsWith<IllegalArgumentException> { a.addWidget("tiempo", wide = false) }
        a.moveWidget("hrv", 0)
        a.setWidgetWide("week", false)
        val expected = listOf(WidgetSlot("hrv", false), WidgetSlot("week", false), WidgetSlot("sleep", false))
        assertEquals(expected, a.widgetSlots)
        assertEquals(expected, app(store).widgetSlots)  // otra vez abierta, igual
        assertTrue(a.widgetChoices().single { it.key == "hrv" }.inUse)
        assertTrue(!a.widgetChoices().single { it.key == "steps" }.inUse)
        a.moveWidget("sleep", 99)  // fuera de rango: al final
        assertEquals("sleep", a.widgetSlots.last().key)
        // El orden no va en los datos que se sincronizan
        assertTrue(!store.read("brivel.data")!!.contains("\"hrv\",\"wide\""))
        a.deleteAll()
        assertNull(store.read("brivel.widgets.today"))
    }

    @Test fun `lo guardado por una versión vieja no rompe Hoy`() {
        assertEquals(listOf(WidgetSlot("sleep", true)),
            cleanSlots(listOf(WidgetSlot("viejo", false), WidgetSlot("sleep", true), WidgetSlot("sleep", false))))
        val store = MemoryStore().apply { write("brivel.widgets.today", "esto no es JSON") }
        assertEquals(DEFAULT_WIDGETS, app(store).widgetSlots)
    }

    @Test fun `sin reloj dicen cómo tener el dato y con datos dan el valor frente a tu rango`() {
        val store = MemoryStore()
        val a = app(store)
        listOf("sleep", "hrv", "restingHR", "steps", "weight", "form", "nextRace", "badge").forEach { a.addWidget(it, false) }
        val empty = a.todayWidgets().associateBy { it.key }
        assertNull(empty.getValue("hrv").value)
        assertEquals("Conecta Health Connect o tu reloj", empty.getValue("hrv").empty)
        assertEquals("Apunta tu peso", empty.getValue("weight").empty)
        assertEquals("/progreso/medidas", empty.getValue("weight").target)  // pulsarlo abre «Tus medidas»: de 3 toques a 1
        assertEquals("Sin carrera a la vista · Añadir una en Objetivo", empty.getValue("nextRace").empty)
        assertEquals("Conecta intervals.icu", empty.getValue("form").empty)
        assertTrue(empty.getValue("badge").value != null)  // la medalla más cerca siempre hay

        a.logMeasure("weight", 72.5)
        val wellness = (0 until 30).map { d ->
            buildJsonObject {
                put("id", today.minusDays(d).toString())
                put("sleepSecs", if (d == 0) 6 * 3600 + 40 * 60 else 7 * 3600 + (d % 3) * 600)
                put("hrv", 58.0 + (d % 5)); put("restingHR", 49 + d % 3); put("steps", 9640)
                put("ctl", 50.0); put("atl", 62.0)
            }
        }
        store.write("brivel.data", Json.encodeToString(AppData.serializer(),
            a.data.copy(cache = IntervalsCache(buildJsonObject {}, wellness, emptyList(), today.toString()))))
        val w = app(store).todayWidgets().associateBy { it.key }
        assertEquals("6\u00A0h 40\u00A0min", w.getValue("sleep").value)
        // El estado lo decide la tendencia de 7 días y no la noche suelta: 6 h 40 min una noche no saca el sueño de tu
        // rango (R7 P1, decisión 8 del director). Antes esta misma noche salía «por debajo de tu normal»
        assertEquals("en tu rango", w.getValue("sleep").detail)
        assertEquals("ms", w.getValue("hrv").unit)
        assertEquals("72,5", w.getValue("weight").value)
        assertEquals("9640", w.getValue("steps").value)
        assertEquals("-12", w.getValue("form").value)
        assertEquals("cargado: entrenando fuerte", w.getValue("form").detail)
    }

    @Test fun `Progreso lleva arriba los cuatro que elige cada uno`() {
        val store = MemoryStore()
        val a = app(store)
        assertEquals(DEFAULT_TILES, a.progressTiles().map { it.key })
        assertEquals("Nivel 1", a.progressTiles().single { it.key == "medals" }.value)
        assertFailsWith<IllegalArgumentException> { a.setProgressTiles(listOf("hrv", "vo2max", "steps")) }  // tienen que ser 4
        assertFailsWith<IllegalArgumentException> { a.setProgressTiles(listOf("hrv", "hrv", "steps", "form")) }
        assertFailsWith<IllegalArgumentException> { a.setProgressTiles(listOf("hrv", "vo2max", "steps", "tiempo")) }
        a.setProgressTiles(listOf("hrv", "vo2max", "waist", "form"))
        assertEquals(listOf("hrv", "vo2max", "waist", "form"), app(store).progressTiles().map { it.key })
        assertEquals(4, a.tileChoices().count { it.inUse })
        a.logMeasure("waist", 82.0)
        assertEquals("82,0" to "cm", a.progressTiles().single { it.key == "waist" }.let { it.value to it.unit })
        assertEquals(DEFAULT_TILES, cleanTiles(listOf("viejo", "sleep")))  // lo guardado por una versión vieja
    }

    @Test fun `la próxima carrera cuenta los días que faltan`() {
        val a = BrivelApp(MemoryStore(), MemoryStore(), { today })
        a.saveProfile(profile)
        a.setGoal(GoalKind.RACE, RaceInfo("10 km de prueba", "running", "2026-12-19", distanceKm = 10.0))
        a.addWidget("nextRace", wide = true)
        val race = a.todayWidgets().single { it.key == "nextRace" }
        assertEquals("26" to "días", race.value to race.unit)
        assertEquals("10 km de prueba", race.detail)
    }

    private fun LocalDate.minusDays(d: Int) = LocalDate.fromEpochDays(toEpochDays() - d)

    @Test fun `el widget sin datos del reloj dice lo que cada plataforma puede conectar y al pulsarlo abre esa conexión`() {
        val cases = listOf(
            Triple("/perfil/ajustes/garmin", CONNECT_EMPTY_WEB, "Conecta intervals.icu para verlo aquí"),
            Triple("/perfil/ajustes/salud", CONNECT_EMPTY_ANDROID, "Conecta Health Connect o tu reloj"),
            Triple("/perfil/ajustes/salud", CONNECT_EMPTY_IOS, "Conecta Apple Salud o tu reloj"))
        for ((route, text, expected) in cases) {
            val a = app(MemoryStore()).apply { connectRoute = route; connectEmpty = text; addWidget("sleep", false) }
            val sleep = a.todayWidgets().single { it.key == "sleep" }
            assertEquals(expected, sleep.empty)
            assertEquals(route, sleep.target)
            assertEquals(expected, a.progressTiles().first { it.key == "sleep" }.empty)  // Progreso dice lo mismo
        }
    }

    @Test fun `el aviso de fin del descanso dice qué serie viene y, sin datos, empuja a la siguiente`() {
        assertEquals("Siguiente: serie 3 de Sentadilla con mancuernas", restNextText("Sentadilla con mancuernas", 3))
        assertEquals("A por la siguiente serie.", restNextText(null, 3))
        assertEquals("A por la siguiente serie.", restNextText("", 3))
        assertEquals("A por la siguiente serie.", restNextText("Press de banca", 0))
    }
}
