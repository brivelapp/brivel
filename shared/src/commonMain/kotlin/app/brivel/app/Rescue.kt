package app.brivel.app

// Lo guardado que no se puede leer entero (cortado al escribir, un valor que esta versión no conoce, datos de una versión
// más nueva) no se pierde: se aparta tal cual y se abre con todo lo que sí se entiende. Antes la app arrancaba vacía, el
// primer cambio machacaba lo guardado y la sincronización lo borraba también en los demás dispositivos (2026-12-30).

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/** Lo que se pudo leer, y si algo se quedó fuera. */
internal class Loaded(val data: AppData, val damaged: Boolean)

const val RESCUE_TITLE = "Datos sin leer"
const val RESCUE_SAVE = "Guardar una copia"
const val RESCUE_DISCARD = "Descartar"
const val RESCUE_SAVED = "Copia guardada"
internal const val RESCUE_TEXT = "Parte de tus datos no se ha podido leer. No se ha borrado: guarda una copia y escríbenos a hola@brivel.app."

internal fun loadData(raw: String, json: Json): Loaded {
    val whole = decode(json) { decodeFromString<AppData>(raw) }
    if (whole != null && whole.schema <= SCHEMA) decode(json) { migrate(whole) }?.let { return Loaded(it, damaged = false) }
    val fields = decode(json) { parseToJsonElement(raw) } as? JsonObject ?: return Loaded(AppData(), damaged = true)
    // Con el esquema de esta versión: lo nuevo que no entiende se queda en la copia apartada
    val schema = minOf((fields["schema"] as? JsonPrimitive)?.intOrNull ?: SCHEMA, SCHEMA)
    var good = JsonObject(mapOf("schema" to JsonPrimitive(schema)))
    for ((name, value) in fields) if (name != "schema") {
        fun reads(v: JsonElement) = decode(json) { decodeFromJsonElement(AppData.serializer(), JsonObject(mapOf(name to v))) } != null
        val part: JsonElement? = when {
            reads(value) -> value
            value is JsonArray -> JsonArray(value.filter { reads(JsonArray(listOf(it))) })
            value is JsonObject -> JsonObject(value.filter { (k, v) -> reads(JsonObject(mapOf(k to v))) }).takeIf(::reads)
            else -> null
        }
        if (part != null) good = JsonObject(good + (name to part))
    }
    val data = decode(json) { migrate(decodeFromJsonElement(AppData.serializer(), good)) }
    return Loaded(data ?: AppData(), damaged = true)
}

/** Lo que dé `block`, o null si el texto no es lo que se esperaba. */
private fun <T> decode(json: Json, block: Json.() -> T): T? = try {
    json.block()
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {  // un valor fuera de rango o una fecha imposible, al migrar
    null
}
