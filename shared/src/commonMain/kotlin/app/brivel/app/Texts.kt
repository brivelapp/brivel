package app.brivel.app

// Lenguaje llano primero, el término técnico al tocar (docs/VISION.md §4, principio 2).

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray

val SPORT_LABEL = mapOf("running" to "Carrera", "cycling" to "Bici", "swimming_pool" to "Natación",
    "swimming_open" to "Aguas abiertas", "walking" to "Caminar", "strength" to "Fuerza", "triathlon" to "Triatlón",
    "duathlon" to "Duatlón")

val WEEKDAY_SHORT = mapOf("MON" to "L", "TUE" to "M", "WED" to "X", "THU" to "J", "FRI" to "V", "SAT" to "S", "SUN" to "D")
val WEEKDAY_LABEL = mapOf("MON" to "Lunes", "TUE" to "Martes", "WED" to "Miércoles", "THU" to "Jueves",
    "FRI" to "Viernes", "SAT" to "Sábado", "SUN" to "Domingo")
val MONTH_LABEL = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre",
    "octubre", "noviembre", "diciembre")

// «¿Tienes reloj?»: la única invitación a conectar el reloj en Hoy, que se puede cerrar (decisión 7 del director; R3a P7,
// R3c P13). Cerrada, queda la línea del detalle de la sesión. Las dos llevan a la conexión de cada plataforma
const val CONNECT_TITLE = "¿Tienes reloj?"
const val CONNECT_TEXT = "Conéctalo para enviarle la sesión del día y que Brivel ajuste el plan con cómo duermes. Si lo cierras, está en Perfil → Ajustes."
const val CONNECT_LINE = "¿Tienes reloj? Conéctalo para enviarle la sesión."
const val CONNECT_ACTION = "Conectar"

// Los vacíos dicen qué irá ahí y piden solo lo que esa plataforma puede conectar (R8 §P8, UX-R08-018). La app elige cuál en
// BrivelApp.connectEmpty; al pulsarlos abren su conexión (WidgetView.target)
const val CONNECT_EMPTY_WEB = "Conecta intervals.icu para verlo aquí"
const val CONNECT_EMPTY_ANDROID = "Conecta Health Connect o tu reloj"
const val CONNECT_EMPTY_IOS = "Conecta Apple Salud o tu reloj"

const val EMPTY_ROUTINES = "Aún no tienes ninguna. Los días que elijas, tu rutina ocupa el lugar de la fuerza del plan."
const val EMPTY_SESSIONS = "Aún no tienes ninguna. Móntala paso a paso: irá al calendario y al reloj como las del plan."
const val EMPTY_GEAR = "Aún no tienes zapatillas ni bicis. Añádelas para saber cuántos kilómetros llevan."
const val EMPTY_RECORDS = "Aparecerán cuando entrenes"
const val EMPTY_WEB_HEALTH = "Este navegador no puede leer Apple Salud ni Health Connect. Para ver aquí tu sueño y tu pulso, conéctalos en la app del móvil y activa «Otros dispositivos»."

// La fuerza sin rutina (decisión 3 de Gabriel, 2026-12-09; R8 P3): un botón y un nombre, iguales en Hoy, Entrenar, el
// título de la sesión y el Calendario. «Entreno libre» no se entendía solo (2026-11-23) y scripts/reglas.mjs lo veta.
// En Entrenar, los días con fuerza del plan o de una rutina, la píldora abre esa y «Entrenar sin rutina» va debajo (R3b C1)
const val NO_ROUTINE_ACTION = "Entrenar sin rutina"
const val NO_ROUTINE_NAME = "Fuerza sin rutina"
const val NO_ROUTINE_HINT = "Tú eliges los ejercicios y las series."
const val NO_ROUTINE_REPLACES = "Sustituye a la fuerza de hoy hasta que la descartes."
const val NO_ROUTINE_TODAY = "Si te apetece entrenar hoy, elige una o hazlo sin rutina."
const val TODAY_STRENGTH_START = "Empezar la fuerza de hoy"
const val TODAY_STRENGTH_GO_ON = "Seguir con la fuerza"

/** Nombre llano y cómo saber si vas bien (prueba del habla). [Práctica: ACSM] */
val PLAIN_SESSION: Map<String, Pair<String, String>> = mapOf(
    "recovery" to ("Suave" to "Muy tranquilo: podrías ir cantando."),
    "aerobic" to ("Rodaje suave" to "Puedes mantener una conversación sin quedarte sin aire."),
    "long" to ("Tirada larga" to "Más tiempo que otros días, pero siempre pudiendo hablar."),
    "threshold" to ("Ritmo exigente" to "Constante y exigente: solo puedes decir frases cortas."),
    "vo2max" to ("Series intensas" to "En cada serie casi no puedes hablar; entre series, muy suave."),
    "tempo" to ("Ritmo de carrera larga" to "Firme pero controlado: frases cortas, como en una maratón."),
    "anaerobic" to ("Esfuerzos muy intensos" to "Series muy cortas a tope, con descanso largo entre ellas."),
    "neuromuscular" to ("Aceleraciones cortas" to "Arrancadas de pocos segundos con recuperación completa."),
    "race_specific" to ("Ritmo de tu carrera" to "Bloques al ritmo que quieres llevar el día de la prueba."),
    "brick" to ("Bici y carrera seguidas" to "Bici y, sin parar, a correr: acostumbra las piernas al cambio."),
    "test" to ("Test para fijar tus zonas" to "Al máximo que puedas sostener; sirve para calcular tus ritmos."),
    "strength" to ("Fuerza" to "Ejercicios de fuerza con el esfuerzo indicado en cada serie."),
)

/** Los tests de campo por su id: nombre, para qué sirve y el resultado que se apunta (FieldTests.kt). */
val TEST_TITLE: Map<String, Triple<String, String, String?>> = mapOf(
    "R-TEST-LTHR" to Triple("Test de 30 minutos", "Para darte ritmos de verdad, Brivel necesita medirte una vez: desde ahí, cada sesión llevará tu ritmo en min/km.", "threshold"),
    "C-TEST" to Triple("Test de 30 minutos", "Sin potenciómetro, por pulso: desde ahí, cada salida llevará sus pulsaciones.", "lthr"),
    "C-TEST-FTP" to Triple("Test de 20 minutos", "Tus salidas llevan potenciómetro: con este test Brivel calcula tu potencia umbral y cada sesión de bici llevará sus vatios.", "ftp"),
    "S-TEST-CSS" to Triple("Test de 400 y 200 m", "Para calcular tu ritmo umbral en el agua y darte el de cada serie.", null),
)
val EFFORT_LABEL = mapOf("easy" to "Fácil", "normal" to "Normal", "hard" to "Dura")

const val TEST_REASON = "Hoy toca un test: Brivel aún no conoce tus ritmos, o hace más de 10 semanas que no los mides."

/** Lo que se apunta tras cada test: el dato principal y, si lo hay, el pulso. */
val TEST_FIELDS: Map<String, Pair<String, String?>> = mapOf(
    "threshold" to ("Distancia en los 30 minutos (km)" to "Pulso medio de los últimos 20 minutos (opcional)"),
    "ftp" to ("Potencia media de los 20 minutos (W)" to null),
    "lthr" to ("Pulso medio de los últimos 20 minutos" to null),
)

/** El nombre llano según el deporte donde «rodaje» o «tirada» no encajan. */
val SPORT_TITLE: Map<Pair<String, String>, String> = mapOf(
    ("walking" to "aerobic") to "Caminata a buen paso", ("walking" to "long") to "Caminata larga",
    ("swimming_pool" to "aerobic") to "Nado suave", ("swimming_pool" to "long") to "Nado largo",
    ("swimming_open" to "aerobic") to "Nado suave", ("swimming_open" to "long") to "Nado largo",
    ("cycling" to "long") to "Salida larga",
)

/**
 * Lo que se dice antes de conectar intervals.icu: qué datos pide Brivel y para qué (sus condiciones de la API, desde el
 * 2026-12-31, piden explicarlo antes de pedir acceso). Cuadra con INTERVALS_SCOPES y con la política de privacidad.
 */
const val INTERVALS_ACCESS = "Brivel leerá de intervals.icu tus actividades, tu sueño, tu variabilidad del pulso, tu pulso en reposo y tus " +
    "ajustes, para planificar y enseñarte tu progreso. También podrá poner nombre a tus actividades y mandar sesiones a " +
    "tu calendario. Los datos se quedan en este dispositivo (y en tus otros dispositivos, cifrados, si activas «Otros " +
    "dispositivos»), no se usan para IA y puedes desconectar cuando quieras."

private const val NOT_MEDICAL = "No es una medición médica: si te encuentras mal, consulta a tu médico."

/**
 * Antes del permiso de leer la salud: para qué y dónde quedan los datos. Con «Otros dispositivos» activado, la copia
 * cifrada lleva también la salud (sync/Merge.kt), así que no se promete que no salgan (UX-R08-019).
 */
fun healthReadNote(source: String, device: String): String =
    "Brivel lee tu sueño, tu pulso y tus entrenos de $source para ajustar tu plan. Se quedan en este $device; si activas " +
        "«Otros dispositivos», viajan cifrados a los tuyos."

/** La confirmación de «Borrar todo», igual en las tres: lo que se borra y lo que no, según el estado real (UX-R03c-006). */
fun deleteAllMessage(device: String, garmin: Boolean, synced: Boolean): String = listOfNotNull(
    "Se borran de este $device tu perfil, tu objetivo, tu historial y tus conexiones. No se puede deshacer.",
    "Garmin se desconecta, para que deje de mandar tus datos a Brivel.".takeIf { garmin },
    "La copia cifrada del servidor se queda: si quieres quitarla también, bórrala antes en «Otros dispositivos».".takeIf { synced },
    "Tus datos en intervals.icu no se tocan.",
).joinToString(" ")

const val DELETE_GARMIN_FAILED = "No se ha podido desconectar Garmin, así que no se ha borrado nada. Prueba con conexión."

/** Términos técnicos con su explicación (se muestran al tocar). */
val GLOSSARY: Map<String, String> = mapOf(
    // Antes «Forma física» (CTL) y «Forma» (TSB): nadie de fuera del deporte los entendía (2026-12-01)
    "Carga acumulada" to "Cuánto has entrenado en las últimas 6 semanas, contando más lo reciente. Sube despacio si " +
        "entrenas con constancia y baja si lo dejas. Cuanto más alta, más entrenamiento aguanta tu cuerpo.",
    "Fatiga" to "Lo entrenado en la última semana (ATL). Sube rápido tras días duros y baja al descansar.",
    // Los mismos umbrales que la tarjeta y el widget (freshnessText en Widgets.kt): antes el glosario decía 0 y la
    // tarjeta −10 y +5 para lo mismo (crítica de R8 a R7 P4)
    "Frescura" to "Tu carga acumulada menos tu fatiga. Por debajo de −10: estás cargando, lo normal en semanas de " +
        "entrenamiento. Por encima de +5: estás fresco, buen momento para una carrera o un test.",
    // Describen el dato y lo que hace Brivel con él, sin interpretar la salud (docs/CUMPLIMIENTO.md, UX-R08-020)
    // Decisión 5 de Gabriel (2026-12-09, R8 P6): el nombre llano se ve y la sigla queda aquí, al tocar
    "Variabilidad del pulso" to "Cuánto cambia el tiempo entre un latido y el siguiente, según tu reloj. " +
        "En siglas, VFC (en inglés, HRV). Si la media de tus últimos 7 días se sale de tu rango, Brivel quita la intensidad ese " +
        "día. $NOT_MEDICAL",
    "Pulso en reposo" to "Tus pulsaciones en reposo, según tu reloj, frente a tu rango. En siglas, FC. $NOT_MEDICAL",
    "Capacidad aeróbica" to "El oxígeno máximo que puedes usar (en siglas, VO2max). Es una estimación de tu reloj; sube " +
        "con el entrenamiento.",
)

/** Etiqueta de evidencia al final de un motivo ("… [Verificado]") separada del texto. */
fun splitEvidence(text: String): Pair<String, String?> {
    val m = Regex("""^(.*?)\s*\[(Verificado|Práctica|Inferencia)\]$""").find(text) ?: return text to null
    return m.groupValues[1] to m.groupValues[2]
}

val EVIDENCE_MEANING = mapOf(
    "Verificado" to "Lo respaldan estudios publicados.",
    "Práctica" to "Práctica habitual de entrenadores, sin un ensayo que la compare con otras.",
    "Inferencia" to "Regla propia razonada a partir de las fuentes; aún sin comprobar directamente.",
)

fun goalLabel(goal: UserGoal): String = when (goal.kind) {
    GoalKind.RACE -> goal.race?.name ?: "Carrera"
    GoalKind.FITNESS -> "Cardio y salud"
    GoalKind.STRENGTH -> "Fuerza y músculo"
    GoalKind.HEALTH -> "Mejorar mi salud a largo plazo"
    GoalKind.OWN -> "Ya tengo mi rutina"
}

/**
 * Título de una actividad según lo que fue de verdad, por su tiempo en las 7 zonas de FC de intervals.icu
 * (Z1, Z2, Z3, Z4, Z5a, Z5b, Z5c), en vez del nombre automático del reloj. [Inferencia: umbrales propios]
 */
fun activityTitle(activity: JsonObject): String? {
    val sport = app.brivel.intervals.HEALTH_ACTIVITY_SPORTS[
        (activity["type"] as? JsonPrimitive)?.content] ?: return null
    val label = SPORT_LABEL[sport] ?: return null
    if (sport == "strength") return label
    val zones = (activity["icu_hr_zone_times"] as? kotlinx.serialization.json.JsonArray)
        ?.map { (it as? JsonPrimitive)?.doubleOrNull ?: 0.0 } ?: return null
    val total = zones.sum()
    if (total <= 0 || zones.size < 7) return null
    val f = zones.map { it / total }
    val minutes = ((activity["moving_time"] as? JsonPrimitive)?.doubleOrNull ?: 0.0) / 60
    val kind = when {
        f[5] + f[6] >= 0.05 && f[3] + f[4] + f[5] + f[6] >= 0.15 -> "Series muy intensas"
        f[4] >= 0.10 -> "Series de capacidad aeróbica"
        f[3] >= 0.20 -> "Umbral"
        f[2] >= 0.25 -> "Tempo (Z3)"
        minutes >= 90 && f[0] + f[1] >= 0.8 -> "Tirada larga (Z2)"
        f[0] >= 0.7 && minutes < 50 -> "Recuperación (Z1)"
        else -> "Rodaje suave (Z2)"
    }
    return "$label · $kind"
}

/** Aviso de salud: sustituye al cuestionario de cribado (decisión del 2026-10-21, docs/CUMPLIMIENTO.md). */
const val HEALTH_NOTICE = "Brivel no es un servicio médico ni sustituye el consejo de un profesional sanitario. " +
    "Consulta a tu médico antes de empezar o de subir la intensidad si tienes una enfermedad del corazón, metabólica " +
    "(como la diabetes) o del riñón, si estás embarazada o tienes una lesión. Si al entrenar notas dolor en el pecho, " +
    "falta de aire con poco esfuerzo, mareos o palpitaciones, para y consulta. Al continuar confirmas que entrenas bajo " +
    "tu responsabilidad."

const val MIN_AGE = 14  // LOPDGDD art. 7: edad mínima para consentir en España (CUMPLIMIENTO #17)

// Desde 1900: un año a medio teclear («19») no es una edad
fun ageAllowed(birthYear: Int, currentYear: Int): Boolean = birthYear >= 1900 && currentYear - birthYear >= MIN_AGE

const val PRIVACY_NOTE = "Tus datos se guardan en este móvil. Solo si activas «Otros dispositivos», Brivel guarda " +
    "además una copia cifrada que solo tus dispositivos pueden leer. Si conectas intervals.icu, la app habla directamente " +
    "con intervals.icu con tu clave, que se guarda cifrada en el almacén seguro del sistema."

private val CONFLICT_LABEL = mapOf("profile" to "tu perfil", "goal" to "tu objetivo", "weekChanges" to "los cambios de la semana",
    "readiness" to "cómo estabas un día", "choices" to "el deporte elegido un día", "intervalsAthlete" to "el atleta de intervals.icu",
    "reminderHour" to "el recordatorio")

/** Aviso tras sincronizar cuando los dos dispositivos cambiaron lo mismo (sync/Merge.kt): gana el del servidor. */
fun conflictMessage(conflicts: Set<String>): String? = conflicts.takeIf { it.isNotEmpty() }
    ?.joinToString(", ") { CONFLICT_LABEL[it] ?: it }
    ?.let { "Cambiaste $it aquí y en otro dispositivo a la vez: se ha quedado lo del otro." }

/** Versión de la política de privacidad que se acepta al activar la sincronización (web/public/privacidad.html). */
const val PRIVACY_POLICY_VERSION = "2026-11-19.7"

// Sincronización (docs/SINCRONIZACION.md): los mismos textos que web/src/Sync.tsx
const val SYNC_INTRO = "Opcional. Sin activarlo, tus datos siguen solo en este móvil y no pasan a uno nuevo: tampoco entran en su copia " +
    "de seguridad."
const val SYNC_ACTIVE = "Una copia cifrada en el servidor que solo tus dispositivos pueden leer."
const val SYNC_CONSENT = "Acepto que Brivel guarde en su servidor una copia cifrada de mis datos, también los de salud, para usarlos " +
    "en mis dispositivos. Puedo retirarlo cuando quiera borrando la copia. Detalles en brivel.app/privacidad."
const val SYNC_AGE = "Tengo 14 años o más"
const val SYNC_POLICY_CHANGED = "La política de privacidad ha cambiado: la copia cifrada lleva ahora también el resumen de tus " +
    "actividades importadas o grabadas (sin el recorrido), tu material, tus medallas y más datos de salud de tu reloj y tu " +
    "báscula. Hasta que lo aceptes, este dispositivo no sincroniza. Detalles en brivel.app/privacidad."
const val SYNC_ACCEPT = "Acepto y sigo sincronizando"
const val SYNC_NO_RECOVERY = "Nadie puede recuperar el código. Si lo pierdes y no te queda ningún dispositivo con Brivel, la copia " +
    "se pierde; los datos de cada dispositivo siguen en él."
const val SYNC_JOIN_NOTE = "Se juntan los datos de este móvil con los de la copia."

// Garmin Connect (política de privacidad, apartado 5): los mismos textos que web/src/Garmin.tsx
const val GARMIN_POLICY_VERSION = "2026-12-30.8"
const val GARMIN_TITLE = "Garmin Connect™"
const val GARMIN_INTRO = "Opcional y en pruebas. Tus actividades con su recorrido, sueño, pasos, pulso en reposo y variabilidad del pulso del reloj, " +
    "para adaptar tu plan."
const val GARMIN_HOW = "Garmin manda tus datos al servidor de Brivel, que los cifra al llegar para tus dispositivos y los borra en " +
    "cuanto uno los descarga (o a los 30 días). Brivel no puede leerlos ni los vende. Si sincronizas, la conexión vale para " +
    "todos tus dispositivos."
const val GARMIN_CONSENT = "Acepto que Brivel reciba mis datos de Garmin, también los de salud y el recorrido de mis actividades, para " +
    "enseñármelos y adaptar mi plan. Puedo retirarlo cuando quiera desconectando. Detalles en brivel.app/privacidad."
const val GARMIN_PAUSED_TITLE = "Garmin en pausa"
const val GARMIN_POLICY_CHANGED = "La política de privacidad ha cambiado: de cada actividad llega ahora también su fichero, con tu " +
    "recorrido por GPS y la altitud si tu reloj los graba. Pasa cifrado por el servidor, que lo borra al descargarlo, y se queda " +
    "solo en el dispositivo que lo descarga. Hasta que lo aceptes, aquí no entra nada nuevo de Garmin. Detalles en brivel.app/privacidad."
const val GARMIN_ACCEPT = "Acepto y sigo con Garmin"
const val GARMIN_DISCONNECT = "Se desconecta en todos tus dispositivos: el servidor borra al momento lo pendiente y deja de recibir tus datos. " +
    "Lo ya descargado se queda."

/** Lo que enseña la tarjeta de Garmin conectada: los datos llegan solos al abrir la app o al deslizar hacia abajo. */
fun garminStatus(syncedAt: String?): String =
    (if (syncedAt != null) "Conectado. Último envío: ${dateLabel(syncedAt)}." else "Conectado. Aún no ha llegado nada: sincroniza el reloj.") +
        " Se actualiza solo al abrir Brivel o al deslizar hacia abajo."

// Enlaces que la app tiene que tener a mano (CUMPLIMIENTO #1, #2 y #19: la AGPL pide ofrecer el código)
const val PRIVACY_URL = "https://brivel.app/privacidad"
const val TERMS_URL = "https://brivel.app/terminos"
const val SOURCE_URL = "https://github.com/brivelapp/brivel"

// Perfil (lienzo de Pulso, opción B, 2026-11-03): caminar no se elige; siempre cuenta y es el plan si no hay otro deporte
val PICKABLE_CARDIO = listOf("running", "cycling", "swimming_pool")
const val MAX_DAY_MINUTES = 300  // 5 h: las tiradas largas de bici del domingo

/** Marca o desmarca un deporte. Sin ninguno queda caminar: el plan necesita al menos uno (Planner.kt). */
fun toggleCardio(cardio: List<String>, sport: String): List<String> {
    val picked = cardio.filter { it in PICKABLE_CARDIO }
    return (if (sport in picked) picked - sport else picked + sport).ifEmpty { listOf("walking") }
}

/** El tiempo de la semana: «45 min», «2 h», «4 h 45 min». */
fun weekTimeText(days: Map<String, Int>): String {
    val m = days.values.sum()
    return hoursMinutes(m)
}

// Importar varios archivos a la vez (R3b C5, con los textos de R8 y R9): el aviso mientras importa y al acabar
fun importingText(n: Int, of: Int): String = "Importando $n de $of…"
fun importedText(count: Int): String = if (count == 1) "Actividad importada" else "$count actividades importadas"

// Permisos denegados, con salida (UX T6, P12): cada negativa dice qué pasa y lleva a un sitio al que ir. Los textos son
// de aquí para que Android e iOS digan lo mismo; el salto a los ajustes del sistema es de cada plataforma.
const val PERMISSION_NOTIFICATIONS_DENIED = "Sin permiso para avisarte. Actívalo en los ajustes de notificaciones de Brivel."
const val PERMISSION_OPEN_SETTINGS = "Abrir ajustes"
const val PERMISSION_OPEN_SETTINGS_IOS = "Abrir Ajustes"
const val PERMISSION_HEALTH_CONNECT_DENIED = "Brivel no tiene permiso para leer tus datos de Health Connect. Puedes darlo allí."
const val PERMISSION_OPEN_HEALTH_CONNECT = "Abrir Health Connect"
const val PERMISSION_HEALTH_CONNECT_MISSING = "Para leer tus datos, este móvil necesita la app Health Connect."
const val PERMISSION_INSTALL_HEALTH_CONNECT = "Instalar Health Connect"
const val PERMISSION_APPLE_HEALTH_EMPTY = "No llega nada: revisa en Salud → Acceso a datos que Brivel pueda leer."
