package app.brivel.android

import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.brivel.app.EMPTY_RECORDS
import app.brivel.app.Metric
import app.brivel.app.CHART_DAYS
import app.brivel.app.CHART_DEFAULT_DAYS
import app.brivel.app.MEASURE_DAYS
import app.brivel.app.MEASURE_DEFAULT_DAYS
import app.brivel.app.RangeState
import app.brivel.app.Tone
import app.brivel.app.WeekState
import app.brivel.app.WeeklyChart
import app.brivel.app.ZoneRow
import app.brivel.app.chartPeriodLabel
import app.brivel.app.chartView
import app.brivel.app.zonesSummary
import app.brivel.app.chartDate
import app.brivel.app.lastDays
import app.brivel.app.Point
import app.brivel.app.ProgressScreen
import app.brivel.app.RecentActivity
import app.brivel.app.BrivelApp
import app.brivel.app.MEASURES
import app.brivel.app.dateLabel
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import kotlin.math.roundToInt

private val BODY = listOf("sleep", "sleepScore", "deepSleep", "remSleep", "hrv", "restingHR", "spo2", "respiration", "stress", "weight", "bodyFat", "steps")

/** Tu evolución: cómo está tu cuerpo frente a tu rango, tu forma y tu actividad (punto 8 de la revisión). */
@Composable
fun ProgressTab(app: BrivelApp, version: Int, act: Act, nav: Nav) {
    val screen = remember(version) { app.progress() }
    var openActivity by rememberSaveable { mutableStateOf<String?>(null) }
    val page = nav.shownPage(Tab.PROGRESO)  // Medallas y Tus medidas tienen su pantalla (2026-11-23); la ruta, en Root (Nav.kt)
    val keep = rememberSaveableStateHolder()  // la raíz sigue igual al volver de una subpantalla (UX-R10a-002)
    when (page) {
        "medals" -> screen.badges?.let { b -> return SubScreen("Medallas", nav::back) { BadgesCard(b) } }
        "measures" -> return SubScreen("Tus medidas", nav::back) { Measures(app, act, screen) }
    }
    openActivity?.let { ActivitySheet(app, act, it) { openActivity = null } }
    keep.SaveableStateProvider("root") { Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Space.screenX, vertical = Space.screenY),
        verticalArrangement = Arrangement.spacedBy(Space.cards)) {
        ScreenTitle("Progreso", subtitle = "Últimos 90 días")
        // Arriba, los cuatro que elige cada uno (decidido el 2026-11-23); debajo, cada parte plegada en una línea
        ProgressTiles(app, version, act, nav)
        if (!screen.linked) Module {
            Secondary("Para ver tu sueño, tu variabilidad del pulso, tu pulso en reposo o tu capacidad aeróbica, conecta Health Connect " +
                "(los datos de tu reloj o tu báscula en este móvil) o tu cuenta de intervals.icu (gratis) en Perfil → Ajustes.")
            SecondaryButton("Ir a Ajustes") { nav.open(Tab.PERFIL, "settings") }  // atrás vuelve aquí (UX-R10a-008)
        }
        screen.badges?.let { b -> RowButton("Medallas", b.next.firstOrNull()?.let { "La más cerca: ${it.title}" } ?: b.nextLevel ?: "") { nav.open(Tab.PROGRESO, "medals") } }
        val body = screen.metrics.filter { it.key in BODY }
        // Desde un widget de Hoy (R3a P2): «body/sleep» abre «Tu cuerpo» con el sueño desplegado; «load», la carga
        val metric = page?.takeIf { it.startsWith("body/") }?.substringAfter('/')
        if (screen.linked && body.isNotEmpty()) Fold("Tu cuerpo", body.take(3).joinToString(", ") { it.label } + if (body.size > 3) "…" else "",
            startOpen = metric != null) {
            Module {
                TitleRow {
                    SectionTitle("Tu cuerpo")
                    Text("tu tendencia · la banda es tu rango", fontSize = Type.caption, color = Palette.muted)
                }
                body.forEachIndexed { i, m -> MetricRow(m, first = i == 0, start = m.key == metric) }
            }
        }
        val training = screen.metrics.filter { it.key !in BODY }
        if (screen.linked && (screen.status != null || training.isNotEmpty())) Fold("Carga y frescura",
            screen.status?.label ?: training.take(3).joinToString(", ") { it.label }, startOpen = page == "load") {
            Module {
                screen.status?.let { st ->
                    // El color sale del tono del núcleo y no de comparar la etiqueta (R8 P5)
                    SectionTitle("Estado: ${st.label.lowercase()}", if (st.tone == Tone.CAUTION) Palette.caution else Palette.text)
                    screen.garminNote?.let { Source(it) }
                    Secondary(st.text)
                }
                // Las tres cifras en llano, sin la línea que hacía de 1,5 puntos un sismógrafo (R7 P4)
                if (screen.load.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.group)) {
                        screen.load.forEach { l ->
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Space.hair)) {
                                Text(l.label, fontSize = Type.caption, color = Palette.muted)
                                Text(l.value, fontFamily = Mono, fontSize = Num.M, fontWeight = FontWeight.SemiBold)
                                Text(l.detail, fontSize = Type.caption, color = Palette.muted)
                            }
                        }
                    }
                    Secondary(screen.loadNote)
                }
                training.forEachIndexed { i, m -> MetricRow(m, first = i == 0 && screen.status == null) }
            }
        }
        screen.weeklyChart?.takeIf { screen.linked }?.let { weekly ->
            val last = weekly.bars.lastOrNull()?.minutes ?: 0
            Fold("Minutos por semana", "Esta semana, $last de ${screen.weeklyTarget}") {
                Module {
                    TitleRow {
                        SectionTitle("Actividad semanal")
                        Text("$last / ${screen.weeklyTarget} min", fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
                    }
                    ProgressLine(last.toFloat() / screen.weeklyTarget)
                    // La frase ya contesta; la gráfica es el detalle (R7 P5)
                    Text(weekly.summary, fontSize = Type.body)
                    Secondary(screen.weeklyTargetNote)
                    Bars(weekly)
                }
            }
        }
        if (screen.predictions.isNotEmpty()) Fold("Predicciones de carrera", screen.predictions.take(2).joinToString(" · ") { "${it.distance} ${it.time}" }) {
            Module {
                SectionTitle("Tiempos previstos")
                screen.garminNote?.let { Source(it) }
                screen.predictions.forEach { p ->
                    Row {
                        Text(p.distance, fontSize = Type.body, modifier = Modifier.weight(1f))
                        Text(p.time, fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
                    }
                }
                screen.predictionSource?.let { Secondary("Calculado con $it (fórmula de Daniels).") }
            }
        }
        if (screen.recent.isNotEmpty()) Fold("Actividades recientes", screen.recent.first().title) {
            Module {
                SectionTitle("Tus últimos entrenamientos")
                screen.recent.forEach { r -> RecentRow(r) { openActivity = it } }
            }
        }
        if (screen.curves.isNotEmpty()) Fold("Curvas de ritmo y potencia", screen.curves.joinToString(" · ") { it.title }) { Curves(screen.curves) }
        RowButton("Tus medidas", if (screen.measures.isEmpty()) "Apunta tu peso o tus perímetros" else screen.measures.joinToString(", ") { it.label }) { nav.open(Tab.PROGRESO, "measures") }
        // Sin récords no se abre una pantalla vacía: la fila lo dice y no lleva flecha
        if (screen.strengthRecords.isEmpty() && screen.milestones.isEmpty()) Module {
            Text("Récords y marcas", fontSize = Type.body, fontWeight = FontWeight.Bold)
            Secondary(EMPTY_RECORDS)
        } else Fold("Récords y marcas", screen.strengthRecords.firstOrNull()?.title ?: screen.milestones.firstOrNull()?.title) { Milestones(screen) }
        Spacer(Modifier.height(24.dp))
    } }
}

/** Los cuatro de arriba; «Editar» abre la lista para elegir otros cuatro. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProgressTiles(app: BrivelApp, version: Int, act: Act, nav: Nav) {
    val tiles = remember(version) { app.progressTiles() }
    var editing by rememberSaveable { mutableStateOf<List<String>?>(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        TextButton(onClick = { editing = tiles.map { it.key } }) { LinkText("Editar") }
    }
    val pairs = LocalDensity.current.fontScale < 1.5f
    tiles.chunked(if (pairs) 2 else 1).forEach { row ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(Space.group)) {
            row.forEach { t ->
                // La tesela abre su métrica, con «Tu cuerpo» y la fila ya desplegadas: la VFC a 90 días baja de 4
                // toques a 2 (R3c P5, UX-R03c-004). El destino lo da el núcleo (widgetTarget en Widgets.kt)
                Module(Modifier.weight(1f).fillMaxHeight()
                    .then(t.target?.let { r -> Modifier.clickable { nav.openWeb(r) } } ?: Modifier)) {
                    Text(t.title, fontSize = Type.body, fontWeight = FontWeight.Bold)
                    if (t.value == null) Secondary(t.empty ?: "") else {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(t.value!!, fontFamily = Mono, fontSize = Num.M, fontWeight = FontWeight.SemiBold)
                            if (t.unit.isNotEmpty()) Text(" ${t.unit}", fontFamily = Mono, fontSize = Type.label, color = Palette.muted)
                        }
                        t.detail?.let { Secondary(it) }
                    }
                }
            }
        }
    }
    editing?.let { chosen ->
        Sheet({ editing = null }, full = false) {
            Column(Modifier.navigationBarsPadding().padding(start = Space.screenX, end = Space.screenX, bottom = Space.section), verticalArrangement = Arrangement.spacedBy(Space.group)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Elige 4", fontSize = Type.cardTitle, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(enabled = chosen.size == 4, onClick = { editing = null; act.run { app.setProgressTiles(chosen) } }) { LinkText("Listo") }
                }
                Secondary("Los cuatro de arriba en Progreso. Lo que no elijas sigue debajo. ${chosen.size} de 4.")
                ChipRow {
                    app.tileChoices().forEach { c ->
                        Chip(selected = c.key in chosen, onClick = {
                            editing = if (c.key in chosen) chosen - c.key else if (chosen.size < 4) chosen + c.key else chosen
                        }, label = { Text(c.title) })
                    }
                }
            }
        }
    }
}

/** Medidas corporales apuntadas a mano (Training.kt): su evolución y el formulario para apuntar la de hoy. */
@Composable
private fun Measures(app: BrivelApp, act: Act, screen: ProgressScreen) {
    var kind by rememberSaveable { mutableStateOf(MEASURES.keys.first()) }
    var value by rememberSaveable { mutableStateOf("") }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }  // por qué no vale lo escrito, junto al campo (UX T6, P10)
    val field = remember { FocusRequester() }
    val measure = MEASURES.getValue(kind)
    /** Apunta la medida; si no vale, el error del núcleo junto al campo, que TalkBack lee, y el foco vuelve a él. */
    fun submit() {
        val v = value.replace(',', '.').toDoubleOrNull()
        val why = measure.error(v)
        problem = why
        if (why != null || v == null) { runCatching { field.requestFocus() }; return }
        act.run("Medida apuntada") {
            app.logMeasure(kind, v)
            value = ""
        }
    }
    Module {
        ChipRow {
            MEASURES.forEach { (k, m) -> Chip(selected = kind == k, label = { Text(m.label) }, onClick = { kind = k; problem = null }) }
        }
        OutlinedTextField(value, { value = it.filter { c -> c.isDigit() || c == ',' || c == '.' }; problem = null },
            label = { Text("Valor (${measure.unit})") }, singleLine = true, isError = problem != null,
            supportingText = {
                val text = problem ?: measure.rangeText
                Text(text, color = if (problem != null) Palette.danger else Palette.muted,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            },
            textStyle = androidx.compose.material3.LocalTextStyle.current.copy(fontFamily = Mono, fontSize = Num.M, fontWeight = FontWeight.SemiBold),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.fillMaxWidth().focusRequester(field).semantics { problem?.let { error(it) } })
        PrimaryButton("Apuntar", Modifier.fillMaxWidth()) { submit() }
        if (screen.measures.isNotEmpty()) SectionTitle("Últimas")
        screen.measures.forEachIndexed { i, m -> MetricRow(m, first = i == 0) }
    }
}

/** Con un decimal: en una medida o un 1RM, medio centímetro o medio kilo cuentan. */
internal fun oneDecimal(v: Double?): String = v?.let { ((it * 10).roundToInt() / 10.0).toString().removeSuffix(".0").replace('.', ',') } ?: "—"

/** Mejores marcas, semanas seguidas cumpliendo la OMS y récords de fuerza; los umbrales, aparte (como web/src/Progress.tsx). */
@Composable
private fun Milestones(screen: ProgressScreen) {
    @Composable fun Line(title: String, detail: String?, value: String) = Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = Type.body)
            detail?.let { Text(it, fontSize = Type.caption, color = Palette.muted) }
        }
        Spacer(Modifier.width(10.dp))
        Text(value, fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold, softWrap = false)
    }
    if (screen.milestones.isNotEmpty() || screen.strengthRecords.isNotEmpty()) Module {
        SectionTitle("Tus hitos")
        screen.milestones.forEach { m -> Line(m.title, listOfNotNull(m.date?.let { dateLabel(it) }, m.source).joinToString(" · ").ifEmpty { null }, m.value) }
        if (screen.strengthRecords.isNotEmpty()) Secondary("Lo más pesado que has levantado en cada ejercicio")
        screen.strengthRecords.forEach { m -> Line(m.title, m.date?.let { dateLabel(it) }, m.value) }
    }
    if (screen.thresholds.isNotEmpty()) Module {
        SectionTitle("Tus umbrales")
        Secondary("De intervals.icu: con ellos salen tus zonas. Cámbialos allí si haces un test.")
        screen.thresholds.forEach { t -> Line(t.label, t.explanation, t.value) }
    }
}

/** Un entrenamiento: al tocarlo, lo medido y los minutos en cada zona. */
@Composable
private fun RecentRow(r: RecentActivity, openActivity: (String) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.clickable { open = !open }, verticalArrangement = Arrangement.spacedBy(Space.text)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SportBadge(r.sport, 32.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(r.title, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
                r.source?.let { Source(it) }
                Text(dateLabel(r.date), fontSize = Type.caption, color = Palette.muted)
            }
            Text("${r.minutes} min", fontFamily = Mono, fontSize = Type.body)
            RowChevron(open)
        }
        if (open) {
            r.own?.let { id ->
                TextButton(onClick = { openActivity(id) }, Modifier.heightIn(min = Target.min).semantics { contentDescription = "Ver la actividad: ${r.title}" }) {
                    LinkText("Ver la actividad")
                    Glyph(R.drawable.ic_chevron_right, 18.dp, tint = Palette.ok)
                }
            }
            r.detail?.let { Secondary(it) }
            Zones(r.zones)
        }
    }
}

/** «Tiempo en zonas» por filas, con su nombre llano y su cifra: la barra sola no se leía (R7 P7). */
@Composable
internal fun Zones(rows: List<ZoneRow>, meanings: Boolean = false) {
    if (rows.isEmpty()) return
    val most = rows.maxOf { it.minutes }
    Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = zonesSummary(rows) },
        verticalArrangement = Arrangement.spacedBy(Space.text)) {
        rows.forEach { r ->
            val name = @Composable { mod: Modifier ->
                Column(mod) {
                    Text(r.label, fontSize = Type.caption, fontWeight = if (r.top) FontWeight.SemiBold else FontWeight.Normal)
                    if (meanings && r.meaning.isNotEmpty()) Text(r.meaning, fontSize = Type.caption, color = Palette.muted)
                }
            }
            val bar = @Composable { mod: Modifier ->
                Box(mod.height(10.dp).clip(RoundedCornerShape(Radius.pill)).background(Palette.chip)) {
                    Box(Modifier.fillMaxWidth(r.minutes.toFloat() / most).fillMaxHeight()
                        .clip(RoundedCornerShape(Radius.pill)).background(Palette.zones[r.zone] ?: Palette.ok))
                }
            }
            if (meanings) {
                // Con su frase el nombre necesita todo el ancho: la barra y la cifra van debajo (con letra grande la frase se rompía letra a letra)
                Column(verticalArrangement = Arrangement.spacedBy(Space.tight)) {
                    name(Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.inCard)) {
                        bar(Modifier.weight(1f))
                        Text(r.text, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted, softWrap = false)
                    }
                }
            } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.inCard)) {
                name(Modifier.weight(1f))
                bar(Modifier.weight(1f))
                Text(r.text, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted, softWrap = false)
            }
        }
    }
}

/** Un indicador: valor, barra frente a tu rango y una frase; al tocarlo, su evolución y qué significa. [start]: llega abierto. */
@Composable
private fun MetricRow(m: Metric, first: Boolean, start: Boolean = false) {
    var open by rememberSaveable { mutableStateOf(false) }
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(start) { if (start) { open = true; view.bringIntoView() } }
    val low = m.normalLow
    val high = m.normalHigh
    val judged = m.judged
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(view).clickable { open = !open }, verticalArrangement = Arrangement.spacedBy(Space.text)) {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.chip))
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(top = if (first) 0.dp else Space.text)) {
            Text(m.label, fontSize = Type.body, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(m.valueText, fontFamily = Mono, fontSize = Type.body, fontWeight = FontWeight.SemiBold)
            RowChevron(open)
        }
        m.source?.let { Source(it) }
        // La cifra grande es la tendencia; el dato del día va debajo, con su fecha si la media se corta (R7 P1)
        m.valueNote?.let { Text(it, fontSize = Type.caption, color = Palette.muted) }
        if (low != null && high != null && judged != null && m.rangeState != RangeState.NONE) {
            val values = m.points.map { it.value }
            val lo = minOf(low, values.min())
            val hi = maxOf(high, values.max())
            val pad = (hi - lo) * 0.15
            val warn = m.rangeTone == Tone.CAUTION
            RangeBar(judged, low, high, lo - pad, hi + pad, !warn)
            // El estado, la frase y el color los da el núcleo (decisión 8 del director): aquí no se calcula nada
            m.rangeText?.let { Text(it, fontSize = Type.caption, color = if (warn) Palette.caution else Palette.muted) }
        }
        m.change?.let {
            Text(it, fontSize = Type.label, fontWeight = if (m.changeGood != null) FontWeight.SemiBold else FontWeight.Normal,
                color = when (m.changeGood) { true -> Palette.ok; false -> Palette.caution; null -> Palette.muted })
        }
        if (open) {
            TrendChart(m)
            Secondary(m.explanation)
        }
    }
}

/** «Tu tendencia» (2026-12-01): cada día en gris, la media de 7 días encima y tu rango de fondo. */
@Composable
private fun TrendChart(m: Metric) {
    val measure = m.key.startsWith("measure-")
    var days by rememberSaveable(m.key) { mutableIntStateOf(if (measure) MEASURE_DEFAULT_DAYS else CHART_DEFAULT_DAYS) }
    ChipRow {
        (if (measure) MEASURE_DAYS else CHART_DAYS).forEach { n -> Chip(days == n, { days = n }, { Text(chartPeriodLabel(n)) }) }
    }
    // La ventana, el resumen para el lector y los pies los da el núcleo (chartView en Charts.kt)
    val view = chartView(m, days)
    val points = view.points
    val trend = view.trend
    // Nadie se queda delante de una gráfica en blanco: se dice por qué y qué hacer (UX-R07-018)
    view.empty?.let { Secondary(it); return }
    if (points.size < 2) return
    val band = Palette.band
    val dot = Palette.muted.copy(alpha = 0.45f)
    val line = Palette.ok
    val ring = Palette.surface
    val low = m.normalLow
    val high = m.normalHigh
    val values = points.map { it.value } + trend.map { it.value }
    val min0 = minOf(values.min(), low ?: values.min())
    val max0 = maxOf(values.max(), high ?: values.max())
    val pad = ((max0 - min0) * 0.08).takeIf { it > 0 } ?: 1.0
    val index = points.withIndex().associate { (i, p) -> p.date to i }
    Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = view.summary }) {
        val inset = 12f  // el punto final no se corta
        fun x(i: Int) = inset + (size.width - 2 * inset) * i / (points.size - 1)
        fun y(v: Double) = (size.height * (1 - (v - (min0 - pad)) / (max0 - min0 + 2 * pad))).toFloat()
        if (low != null && high != null) drawRoundRect(band, Offset(0f, y(high)), Size(size.width, y(low) - y(high)), CornerRadius(8f, 8f))
        points.forEachIndexed { i, p -> drawCircle(dot, if (points.size <= 10) 7f else 4f, Offset(x(i), y(p.value))) }
        if (trend.size > 1) {
            val path = Path()
            trend.forEachIndexed { k, p -> val px = x(index.getValue(p.date)); if (k == 0) path.moveTo(px, y(p.value)) else path.lineTo(px, y(p.value)) }
            drawPath(path, line, style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        trend.lastOrNull()?.let { p ->
            val c = Offset(x(index.getValue(p.date)), y(p.value))
            drawCircle(ring, 11f, c); drawCircle(line, 8f, c)
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(view.fromLabel, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
        Text(view.toLabel, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted)
    }
    ChipRow {
        if (trend.size > 1) LegendKey(line, 14, 3, "Tu tendencia")
        LegendKey(dot, 6, 6, "Cada día")
        if (low != null && high != null) LegendKey(band, 14, 10, "Tu rango")
    }
}

@Composable
private fun LegendKey(color: Color, w: Int, h: Int, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Space.text)) {
        Box(Modifier.width(w.dp).height(h.dp).clip(RoundedCornerShape(Radius.mark)).background(color))
        Text(label, fontSize = Type.caption, color = Palette.muted)
    }
}

@Composable
internal fun Sparkline(points: List<Point>, low: Double?, high: Double?, color: Color, label: String) {
    if (points.size < 2) return
    val band = Palette.band
    val values = points.map { it.value }
    val min = minOf(values.min(), low ?: values.min())
    val max = maxOf(values.max(), high ?: values.max())
    Canvas(Modifier.fillMaxWidth().height(64.dp).semantics { contentDescription = label }) {
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = (size.height * (1 - (v - min) / span)).toFloat()
        if (low != null && high != null) {
            drawRect(band, Offset(0f, y(high)), Size(size.width, y(low) - y(high)))
        }
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
        }
        drawPath(path, color, style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Las semanas: cumplida rellena, por debajo con contorno y la de ahora discontinua (R7 P5). */
@Composable
private fun Bars(weekly: WeeklyChart) {
    if (weekly.bars.isEmpty()) { Secondary(weekly.summary); return }
    val ok = Palette.ok
    val line = Palette.muted
    val dashes = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
    Canvas(Modifier.fillMaxWidth().height(96.dp).semantics { contentDescription = weekly.summary }) {
        val w = size.width / weekly.bars.size
        weekly.bars.forEachIndexed { i, b ->
            val h = (size.height * b.minutes / weekly.top).toFloat()
            val at = Offset(i * w + w * 0.15f, size.height - h)
            val box = Size(w * 0.7f, h)
            when (b.state) {
                WeekState.DONE -> drawRoundRect(ok, at, box, CornerRadius(6f, 6f))
                WeekState.UNDER -> drawRoundRect(line, at, box, CornerRadius(6f, 6f), style = Stroke(width = 4f))
                WeekState.CURRENT -> drawRoundRect(ok, at, box, CornerRadius(6f, 6f), style = Stroke(width = 4f, pathEffect = dashes))
            }
        }
        val ty = (size.height * (1 - weekly.target.toDouble() / weekly.top)).toFloat()
        drawLine(line, Offset(0f, ty), Offset(size.width, ty), strokeWidth = 2f, pathEffect = dashes)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        weekly.labels.forEach { Text(it, fontFamily = Mono, fontSize = Type.caption, color = Palette.muted) }
    }
    ChipRow {
        LegendKey(Palette.ok, 14, 10, "Cumplida")
        LegendKey(Palette.muted, 14, 10, "Por debajo")
        LegendKey(Palette.ok, 14, 10, "En curso")
    }
}
