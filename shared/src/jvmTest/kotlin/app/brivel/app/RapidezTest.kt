package app.brivel.app

import kotlinx.datetime.LocalDate
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertEquals

/** Cuánto tarda cada cosa con años de uso, con un tope: para que un cambio no vuelva lenta la app sin que se note. */
class RapidezTest {
    private val today = LocalDate(2026, 11, 2)
    private fun day(n: Int) = LocalDate.fromEpochDays(today.toEpochDays().toInt() - n).toString()

    private fun usuario(decadas: Int): BrivelApp {
        val n = 3650 * decadas
        val app = BrivelApp(MemoryStore(), MemoryStore(), { today })
        app.saveProfile(UserProfile(birthYear = 1990, level = "intermediate", strength = "gym", cardio = listOf("running", "cycling"),
            days = mapOf("MON" to 60, "TUE" to 45, "THU" to 60, "SAT" to 90)))
        app.setGoal(GoalKind.FITNESS)
        val ejercicios = listOf("Sentadilla con barra", "Press de banca con mancuernas", "Peso muerto rumano", "Press militar con mancuernas", "Dominadas o negativas")
        val days = (0 until minOf(n, 730)).map { DailyHealth(day(it), 420.0 + it % 60, 50.0 + it % 11, 54.0, 76.0, 9000.0) }
        val works = (0 until minOf(n, 730) step 2).map { Workout("w$it", if (it % 3 == 0) "cycling" else "running", "${day(it)}T07:30:00", 45.0, 145.0, 172.0, listOf(600.0, 1200.0, 600.0, 200.0, 50.0, 0.0, 0.0), 9000.0) }
        app.replaceData(app.data.copy(health = HealthSnapshot("Apple Salud", days, works, today.toString()), blockStart = "2026-01-05",
            sets = (0 until n).filter { it % 7 in listOf(1, 3, 5) }.flatMap { d -> ejercicios.flatMap { e -> (1..4).map { SetLog(day(d), e, it, 42.5 + d % 5, 8 + it % 3, 2) } } },
            measurements = (0 until n step 7).map { BodyMeasure(day(it), "weight", 76.0 + it % 5) },
            manualDone = (0 until n step 3).map { ManualDone(day(it), "running") },
            activities = (0 until n step 3).map { OwnActivity("brivel-${day(it)}T18:00:00", "running", "${day(it)}T18:00:00", 2700.0, 9000.0) }))
        return app
    }

    /** Tope en ms con diez años de datos: unas cuatro veces lo que tarda en un portátil de 2018 (medido el 2026-12-30). */
    private val topes = mapOf("guardar" to 400, "hoy" to 60, "calendario" to 120, "progreso" to 120, "ejercicio" to 60, "mis ejercicios" to 40, "abrir la fuerza" to 120,
        "plan entero" to 80)

    @Test fun `con diez años de datos todo responde al momento`() {
        val app = usuario(1)
        repeat(3) { app.markDone(day(1), "running"); app.unmarkDone(day(1), "running"); app.todayScreen(); app.progress(); app.lastStrengthDate() }  // calentar la JVM
        var n = 0
        // Cada medida parte de datos recién cambiados: si no, respondería lo ya calculado. Tiempo de procesador de este hilo, y el
        // mejor de cinco: el de reloj cuenta lo que hagan a la vez los demás (en GitHub falló así el 2026-12-30)
        val hilo = ManagementFactory.getThreadMXBean()
        fun ms(f: () -> Unit) = (1..5).minOf { app.markDone(day(1), "x${n++}"); val t = hilo.currentThreadCpuTime; f(); (hilo.currentThreadCpuTime - t) / 1_000_000 }
        val medido = mapOf<String, () -> Unit>("guardar" to { app.markDone(day(0), "running"); app.unmarkDone(day(0), "running") }, "hoy" to { app.todayScreen() },
            "calendario" to { app.month(2026, 11) }, "progreso" to { app.progress() }, "ejercicio" to { app.exerciseHistory("Sentadilla con barra") },
            "mis ejercicios" to { app.myExercises() }, "abrir la fuerza" to { app.lastStrengthDate() }, "plan entero" to { app.planOverview() }).mapValues { ms(it.value) }
        println("Con diez años de datos (ms): $medido")
        assertEquals(emptyMap(), medido.filter { (que, t) -> t > topes.getValue(que) }, "más lento que su tope")
    }
}
