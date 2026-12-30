package app.brivel.app

// Lo que llega de fuera (el móvil, Garmin, intervals.icu, otro dispositivo) entra solo si puede ser verdad. Una fecha que no
// existe hacía fallar todas las pantallas, también al volver a abrir, y una del año 1 agotaba la memoria al rellenar día a
// día desde ella (DatosDeFueraHostilesTest, 2026-12-30). Los márgenes son anchos: quitan errores, no casos raros.

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

private const val FIRST_DAY = "1990-01-01"
private const val LAST_DAY = "2100-01-01"
private const val MAX_NUMBER = 1e9

private fun isDay(s: String) = s >= FIRST_DAY && s < LAST_DAY && LocalDate.Formats.ISO.parseOrNull(s) != null
private fun isStart(s: String) = s >= FIRST_DAY && s < LAST_DAY && LocalDateTime.Formats.ISO.parseOrNull(s.take(19)) != null
private infix fun Double?.within(range: ClosedFloatingPointRange<Double>) = this?.takeIf { it in range }

private fun DailyHealth.plausible() = copy(
    sleepMinutes = sleepMinutes within 0.0..1440.0, hrv = hrv within 1.0..500.0, restingHr = restingHr within 20.0..200.0,
    weightKg = weightKg within 10.0..500.0, steps = steps within 0.0..300_000.0, vo2max = vo2max within 5.0..110.0,
    deepSleepMinutes = deepSleepMinutes within 0.0..1440.0, remSleepMinutes = remSleepMinutes within 0.0..1440.0,
    spo2 = spo2 within 40.0..100.0, respiratoryRate = respiratoryRate within 2.0..80.0, bodyFat = bodyFat within 1.0..80.0,
    stress = stress within 0.0..100.0)

private fun Workout.plausible() = copy(
    avgHr = avgHr within 20.0..260.0, maxHr = maxHr within 20.0..260.0, distanceMeters = distanceMeters within 0.0..2_000_000.0,
    zoneSeconds = zoneSeconds?.takeIf { z -> z.all { it in 0.0..864_000.0 } })

fun HealthSnapshot.plausible() = copy(days = days.filter { isDay(it.date) }.map { it.plausible() },
    workouts = workouts.filter { isStart(it.start) && it.minutes > 0 && it.minutes <= 14_400 }.map { it.plausible() })

private fun JsonObject.text(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty()

/** Sin los números imposibles, también los de dentro de listas y objetos. */
private fun JsonElement.plausible(): JsonElement? = when (this) {
    is JsonObject -> plausibleObject()
    is JsonArray -> JsonArray(map { it.plausible() ?: return null })
    is JsonPrimitive -> takeIf { isString || (doubleOrNull ?: 0.0) in -MAX_NUMBER..MAX_NUMBER }
}

private fun JsonObject.plausibleObject() = JsonObject(entries.mapNotNull { (k, v) -> v.plausible()?.let { k to it } }.toMap())

fun IntervalsCache.plausible() = copy(athlete = athlete.plausibleObject(),
    wellness = wellness.filter { isDay(it.text("id")) }.map { it.plausibleObject() },
    activities = activities.filter { isStart(it.text("start_date_local")) }.map { it.plausibleObject() })

/** Lo guardado o sincronizado por una versión que aún no lo miraba. */
internal fun AppData.plausible() = copy(health = health?.plausible(), garmin = garmin?.plausible(), cache = cache?.plausible())
