# Sistema de diseño Pulso — apps nativas

> **Estado:** en uso desde el 2026-10-29 · Sustituye a `DISENO_ATHLETIC_PRECISION.md` en las apps (la web prototipo
> sigue con el anterior). Elegido por Gabriel entre diez direcciones (`REVISION_FRONTEND_2026-10-29.md` §3).

Un compañero de salud y rendimiento: tonos de bosque y piel, formas suaves y frases cálidas. **El color dice cómo
estás** (verde bien, ámbar con cuidado, gris descanso) y sale de la misma decisión del motor que la sesión.
Misma identidad en Android e iOS; navegación, hojas y menús, los de cada sistema.

## Tokens

Fuente de verdad: `androidApp/.../Theme.kt`, `iosApp/iosApp/Components.swift` y `:root` de `web/src/styles.css` (mismos
valores; si cambias uno, cambia los tres). Modo claro y oscuro según el ajuste del móvil.

| Token | Oscuro | Claro | Uso |
|---|---|---|---|
| bg | `#0F1412` | `#F3F0E9` | Fondo de pantalla |
| surface | `#18201C` | `#FFFFFF` | Tarjetas |
| chip | `#243029` | `#ECE7DC` | Pastillas, botón secundario, pistas de barras, separadores |
| text | `#EEF2EE` | `#1B2420` | Texto |
| muted | `#A3B0A8` | `#5D6762` | Texto secundario |
| ok | `#5FD3A4` | `#1F7A5C` | Acción principal, estado bien, hecho |
| onOk | `#0B1F16` | `#FFFFFF` | Texto sobre ok |
| okSoft | `#16302A` | `#DCEFE5` | Fondo de la tarjeta de estado "bien", opción elegida |
| band | `#1E4A3B` | `#CDE8DA` | Banda de "tu rango" |
| caution | `#F2B95A` | `#8C5A00` (antes `#9A6400`: 4,1:1 sobre caution-soft; 2026-11-19) | Ajuste, fuera de rango hacia el lado malo |
| cautionSoft | `#3A2E17` | `#F6E7C8` | Fondo de la tarjeta de estado "con cuidado" y del aviso de salud |
| danger | `#FF8A73` | `#B3402A` | Borrar datos |
| inverseOk | `#1F7A5C` | `#5FD3A4` | La acción del aviso («Deshacer») sobre su fondo invertido (`text`): 4,65:1 y 8,59:1. En Android, `inversePrimary`; en iOS, `Palette.inverseOk` (UX T2, 2026-12-08) |
| Zonas Z1–Z6 | `#4ECDC4` `#45B7D1` `#FFA500` `#FF6B35` `#FF4757` `#C0392B` | iguales | Siempre las mismas (app, reloj, documentación); texto `#0B1F22` encima |

Sin morado.

## Escala de tamaños (una sola en las tres)

**Decisión de Gabriel del 2026-12-09 (decisión 4 de la auditoría UX):** una sola escala de espacio, radio y letra en web,
Android e iOS, la de R6 §3 reconciliada con R5, con el **título de la tarjeta de sesión a 22** (revisa la decisión del
2026-10-29, que lo tenía a 24). Mismos nombres en las tres: en Android `Space.screenX`, `Radius.card`, `Type.cardTitle`,
`Num.M`, `Target.large` (`Theme.kt`); en iOS `Space.screenX`, `Radius.card`, `.ui(.cardTitle)`, `.num(.m)`,
`Target.large` (`Components.swift`); en la web `var(--space-screen-x)`, `var(--radius-card)`, `var(--type-card-title)`,
`var(--num-m)`, `var(--target-large)`.

`scripts/reglas.mjs` no deja un tamaño suelto en las pantallas (`letra-suelta-android`, `letra-suelta-ios`,
`letra-suelta-css`, `radio-suelto`, `espacio-suelto`, `alto-de-linea-en-px`). Un valor fuera de la escala con motivo lleva
«fuera de la escala: …» en su línea (el logotipo de Garmin, 7; la etiqueta de las pestañas de Android, que encoge desde 11;
el aire de la portada web; los caracteres que hacen de icono hasta que sean SVG; las cabeceras y las casillas de la tabla
de «Sesión», que encogen desde `caption`). La sesión de fuerza ya está pasada a la escala en las tres plataformas
(decisión 1, 2026-12-10): sus `tope` de `reglas.mjs` están en cero y el trinquete solo puede bajar.

**Cabecera «título primero» (T7.4, R5 §P1).** El título de 26 va siempre en el mismo sitio, en una caja de 44 (48 dp en Android); debajo, el subtítulo de 14 (la fecha, «Por tu cuenta», «Últimos 90 días»); la acción de la pestaña, a la derecha en 44 × 44. La subpantalla lleva el mismo título y un `chevron_left` SVG de 24 dentro de 44. Ningún carácter hace de icono (`caracter-como-icono`).

**La letra crece; el espacio y el radio, no.** La letra va en `sp` (Android), con `relativeTo` (iOS) y en `rem` (web), y
crece con la del sistema o el navegador (letra 2,0, accesibilidad máxima, 200 %). El espacio y el radio van en `dp`, `pt`
y `px`: en la web, en `rem` los márgenes se doblarían al 200 % y a 320 px quedaría la mitad de ancho para el texto. Alto
de línea en la web sin unidad.

**Espacio (11):** `hair` 2 (subtítulo pegado al título) · `tight` 4 (segmentos, pasos, cifra y unidad) · `text` 6 (título
→ motivos, etiqueta → valor) · `row` 8 (chips y botones en fila) · `inCard` 10 (entre piezas de una tarjeta) · `group` 12
(widgets en rejilla, bloques de una sección) · `cards` 14 (entre tarjetas; relleno de `StateCard`) · `screenY` 16 (arriba
y abajo) · `screenX` 18 (margen lateral de **todas** las pantallas y hojas, también Calendario, Perfil y Ajustes, y
relleno de `Module`) · `section` 24 (antes de un título de grupo, final de una subpantalla, huecos de la rejilla del
ordenador) · `screenXWide` 32 (margen a partir de 900 px).

**Radio (7, más la hoja):** `card` 24 · `group` 20 (`StateCard`, listas agrupadas) · `inset` 16 (caja de la cifra,
selector, aviso, menú) · `badge` 12 (deporte, campos, día del calendario) · `cell` 8 (celdas, etiqueta de evidencia) ·
`mark` 4 (marcas y barras finas) · `pill` (cápsula: botones, chips, barras) · `sheet` 28 (hoja de la web; en iOS, la del
sistema). Se juntaron 18 y 16, 10 y 8, y de 2 a 6 en 4; la tarjeta de la portada web (36) pasó a 24.

**Letra (Figtree, 10):** `display` 36/800 (marca en la primera pantalla; la portada web, de 36 a 64 con la ventana) ·
`question` 30/800 (pregunta de la bienvenida) · `screenTitle` 26/800 (pestaña, subpantalla, detalle de Hoy; 32 en la web
a partir de 900 px) · `cardTitle` **22**/800 (título de la sesión y de una hoja) · `title` 20/700 (día de Calendario,
frase de la portada) · `headline` 17/700 (`StateCard`, opción con texto, entradas de la web, que a 16 o más no hacen
zoom en Safari) · `body` 15 (y `section`, 15/700: título de sección y de elemento de lista) · `secondary` 14 · `label`
13/600 (deporte, «Hecha», acciones pequeñas) · `caption` 12 (fuente del dato, días, etiqueta de evidencia y cabeceras de
tabla, que antes iban a 11; `GroupTitle`, 12/700 en mayúsculas). Cualquier nivel puede ir en IBM Plex Mono para cifras en
columna (ejes, `ZoneChip`, duración de los pasos).

**Cifras (IBM Plex Mono 600):** `num.S` 17 (minutos de Tu semana) · `num.M` 22 (minutos de la sesión, valor de un widget,
código de sincronización) · `num.L` 28 (cifra objetivo de la sesión) · `num.XL` 48 (distancia y ritmo grabando) ·
`num.far` 64 (solo en la pantalla completa de la fuerza y de grabar: se lee a un metro; decisión 1, en la web y en
Android desde el 2026-12-10, especificación para las apps en la auditoría, `d1-especificacion.md`).

**Objetivos de toque:** `target.min` 48 dp / 44 pt / 44 px · `target.button` 50 · `target.row` 56 · `target.large` 56
(barra de acción de la pantalla completa; − / +, 56 × 56 como mínimo).

**Sesión de fuerza a un metro** (decisión 1 de Gabriel, 2026-12-09; revisa la regla del 2026-11-18 de «las cifras grandes
encogen hasta caber»): peso y repeticiones, una cifra por fila, de `num.far` 64 **sin encoger**, con − y + de
`target.large` a los lados; si «102,5» no cabe entre ellos, − y + bajan debajo de la cifra. Mantener − o + repite (tras
400 ms, un paso cada 100 ms). «Serie hecha» va fija abajo en la barra de acción (`ActionBar`, R3b C2), con la barra del
descanso encima si está en marcha; en el descanso, la barra lleva −15 s, +15 s y «Saltar». El reloj del descanso, también
de 64, y el anillo crece con él. «Tipo de serie», en una fila que se abre. «Cerrar», con su nombre a la vista. Las
casillas de la tabla de «Sesión» siguen encogiendo. En Android, la cifra crece con la letra del sistema hasta lo que
quepa y nunca baja de 64 dp; − y + repiten con `pointerInput` (sin `combinedClickable`) y las repeticiones son un
control ajustable (`progressBarRangeInfo`); el peso se escribe en la tarjeta, sin diálogo, y el aviso sube lo que mide
la barra de acción (`Notices.liftedBy`) para no taparla.

## Tipografía

Empaquetada (sin peticiones a internet), licencia OFL: **Figtree** (400–800) para la interfaz e **IBM Plex Mono**
(400–600) para números (duraciones, tiempos, valores). Tamaños: los de la escala de arriba.

## Iconos

Trazo 1,8 sobre rejilla de 24, puntas redondas. Navegación e interfaz: Lucide (ISC). Deportes: propios (carrera,
caminar, fuerza) y Lucide (bici, olas). Mismo dibujo en Android (`res/drawable/ic_*.xml`) e iOS
(`Assets.xcassets`, SVG como plantilla). Nada de caracteres sueltos (✓, ◉, ‹) como iconos.

## Componentes (mismo nombre en las dos apps)

ScreenTitle · Module (tarjeta) · StateCard (cómo estás: icono, color y motivos) · SessionCard (pastilla de deporte,
duración, título llano, pasos con ZoneChip) · PrimaryButton/PrimaryStyle y SecondaryButton/SecondaryStyle ·
WeekDots (semana en círculos) · RangeBar (valor frente a tu rango) · ProgressLine · SportBadge · ReasonRow.

**Lo que se abre sigue en su sitio** (Gabriel, 2026-12-31, sobre el formulario de «Preparar una carrera»: «no se siente bien
integrado», «no es la primera vez que tengo que decírtelo»): lo que aparece al pulsar sale dentro de la tarjeta pulsada o justo
debajo, con sus mismos bordes y colores; nunca en un bloque suelto, detrás de otras cosas ni por encima. Los desplegables son
`Fold`, que abre su propia tarjeta (dentro, `Module` y `CheckList` no pintan otra: `LocalInCard` / `inCard`); una opción que
pregunta algo se abre ella misma; una celda de una rejilla explica debajo de su fila. Lo largo, en su pantalla o en una hoja. Lo
comprueban, pulsando cada control de cada pantalla, `web/e2e/aparece.spec.ts`, `ApareceTest` y `testLoQueSeAbreSaleEnSuSitio`.

**Campos de texto:** los de Brivel en la web y en iPhone (`.fieldBox()`); en Android, el de Material con sus colores.

**Notice** (aviso común, UX T2, 2026-12-08; decisión 1 del director del 2026-12-05): todo lo que se dice tras una
acción, uno cada vez, abajo y por encima de lo pegado abajo. Fondo `text`, texto `bg`, radio `inset` 16, alto 48; la acción
(«Deshacer») en `inverseOk`, negrita y subrayada. Dura 10 s con acción y 4 s sin ella, y no se va con el foco o el
puntero dentro (ni, en las apps, con el lector de pantalla activo); se anuncia. Lo reversible se deshace y lo
irreversible se confirma, nunca las dos cosas; toda acción con «Deshacer» tiene además un camino fijo («No la hice»).
Los diálogos quedan para lo que pide decidir. Qué se puede deshacer y sus textos los da el núcleo (`undoText`, `undo`).
Web: `web/src/Notice.tsx`; Android: `Notice.kt` (el `Snackbar` de Material con su propio tiempo, que se para con el
foco dentro; con letra de 1,5 o más, «Deshacer» va debajo del texto); iOS: `iosApp/iosApp/Notice.swift`, en su propia
ventana (`NoticeWindow`) encima de las hojas y de la fuerza, que deja pasar los toques de fuera del aviso (con letra de
accesibilidad, «Deshacer» va debajo del texto).

**Callout** (UX T3, 2026-12-08; decisión 7 del director): tarjeta que invita a algo, con título, texto, una acción
secundaria y, si se puede, «Cerrar». En Hoy, «¿Tienes reloj?» es la única invitación a conectar, debajo de la sesión;
cerrada no vuelve y queda una línea en el detalle de la sesión. Textos y cuándo sale, del núcleo (`connectInvite`,
`CONNECT_*`). **Hoja «Mover»** (decisión 10): un día por fila con una sola acción a la derecha («Mover aquí» o
«Intercambiar»); lo que no se puede elegir va sin botón y con su motivo (`moveSheet`). **Widget con destino:** solo su
título es el botón, con `chevron_right` en icono; mantener pulsado sigue abriendo el menú (`WidgetView.target`). En iOS,
el destino lleva «‹ Hoy» (`BackToToday`), que vuelve en un paso hasta que haya pila; con letra de accesibilidad, el
check-in de «Tu cuerpo hoy» baja bajo la sesión en una línea, y en la hoja «Mover» la acción va debajo del día.
**ReasonRow:** la etiqueta de evidencia es una pastilla pequeña dentro de un botón de 44 × 44.
En Android (T3), las preguntas de «Tu cuerpo hoy» van a todo el ancho de la tarjeta, debajo del porqué: al lado del icono,
el 1 a 5 no cabía en fila y se apilaba. Con letra de 1,5 o más, el check-in baja bajo la sesión y, sin responder, es una
sola línea («Responder 3 preguntas · sin datos de cómo has dormido»), para que la sesión no baje de la pantalla (R1); la
web no tiene esa señal.

## Nombres y verbos

Un nombre por cosa y un verbo por acción, iguales en la web, Android e iOS. Los textos que comparten las tres salen del
núcleo (`shared/.../app/Texts.kt`), no se repiten en cada app. Lo retirado lo vigila `scripts/reglas.mjs`.

| Qué | Se dice | Retirado | Desde |
|---|---|---|---|
| Empezar la fuerza sin rutina (botón, en Hoy y en Entrenar) | **Entrenar sin rutina** (`NO_ROUTINE_ACTION`) | «Entreno libre», «Entrenar fuerza», «empieza en blanco» | 2026-12-09, decisión 3 de Gabriel (R8 P3); regla `nombre-entreno-libre` |
| Esa sesión (título, Hoy, Calendario, «Hoy: …» de Entrenar) | **Fuerza sin rutina** (`NO_ROUTINE_NAME`); lo guardado con el nombre antiguo lo cambia `migrate` | «Entreno libre» | 2026-12-09, decisión 3 |
| La píldora de fuerza de Entrenar (`trainStrengthAction`) | Con la fuerza de hoy (del plan o de una rutina) sin empezar, **Empezar la fuerza de hoy**, y «Entrenar sin rutina» debajo con «Sustituye a la fuerza de hoy hasta que la descartes.»; empezada, **Seguir con la fuerza**, sin el enlace; sin fuerza hoy o ya hecha, **Entrenar sin rutina** | «Entrenar fuerza», que sustituía la del plan sin decirlo (UX-R03b-001) | 2026-12-09, R3b C1 con los nombres de la decisión 3 |
| Las métricas (Hoy y Progreso) | **Variabilidad del pulso** y **Capacidad aeróbica**; la sigla (VFC, HRV, VO2max) solo en la explicación al tocar (`GLOSSARY`) | «VFC» y «VO2max» como nombre | 2026-12-10, decisión 5 de Gabriel (R8 P6) |

### Verbos

Un verbo por acción. Lo retirado lo vigilan `texto-vale` y `texto-toca-boton`.

| Acción | Verbo | Ejemplos | Sustituye a |
| --- | --- | --- | --- |
| Guardar un formulario | **Guardar** | «Guardar», «Guardar objetivo» | «Guardar cambio» → «Guardar» |
| Salir de un modo de edición (orden, elegir 4); los cambios ya están guardados | **Listo** | «Listo» | — |
| Cerrar un aviso o una hoja sin cambiar nada | **Cerrar** | «Cerrar» | «Vale» (alerta de iOS) |
| Confirmar una fecha en el selector nativo | **Aceptar** (lo pone Android) | — | — |
| Echarse atrás | **Cancelar** | «Cancelar» | — |
| Empezar algo que ya existe (rutina, sesión, grabación) | **Empezar** | «Empezar «Pierna»», «Empezar», «Empezar a grabar» | «Hacer «X» hoy», «Empezar «X» hoy» |
| Empezar la fuerza sin rutina | **Entrenar sin rutina** (§P3) | — | «Entrenar fuerza», «Entreno libre» |
| Seguir con lo empezado | **Seguir** | «Seguir con la fuerza» | — |
| Acabar una sesión o una grabación | **Terminar** | «Terminar» | — |
| Salir de la pantalla de fuerza sin terminarla | **Volver a {sitio}** | «Volver a Hoy», «Volver a Entrenar» | «Cerrar la sesión» |
| Crear algo nuevo | **Nueva/Nuevo** en listas; **Añadir** dentro de algo | «Nueva rutina», «Añadir ejercicio» | «Crear mi rutina» → «Nueva rutina» |
| Quitar de una lista sin borrar la cosa | **Quitar** | «Quitar de Hoy», «Quitar el paso 2» | — |
| Borrar para siempre | **Borrar** | «Borrar rutina», «Borrar mis datos» | «Borrar todo» |
| Tirar algo a medias | **Descartar** | «Descartar el entreno» | — |
| Dejar de usar el material (conserva sus km) | **Retirar** | «Retirar» | — |
| Unir o separar un servicio | **Conectar / Desconectar** | «Conectar con intervals.icu», «Desconectar» | «Vincula», «desvinculado» |
| Traer un archivo | **Importar** | «Importar actividad», «Importar un archivo FIT, GPX o TCX» | «Subir actividad», «subir FIT…» |
| Marcar como hecho | **La he hecho** (botón) · **Hecha** (estado) · **Serie hecha** | — | — |

### Siglas

Sin la versión llana delante, una sigla no sale en una pantalla; el término técnico va al tocar (`GLOSSARY`, `MoreInfo`).
Lo vigila `texto-sigla-sola`.

| Sigla | Versión llana |
|---|---|
| VFC, HRV | Variabilidad del pulso |
| VO2max | Capacidad aeróbica |
| FC | pulso («Pulso en reposo», «Pulso máximo», «Pulso umbral») |
| FTP | Potencia umbral |
| CSS | Ritmo umbral en el agua |
| LTHR | Pulso umbral |
| RPE | Esfuerzo (de 1 a 10) |
| RM, RIR | «con un peso que no te deje hacer más», «con 2 en reserva» |
| ATL, CTL, TSB | Fatiga, Carga acumulada, Frescura |

Se quedan: OMS, REM, GPS, y FIT, GPX y TCX detrás de «Importar actividad».

## Números y unidades

Una sola tabla en el núcleo (`shared/.../app/Formats.kt`), con la ortografía de la RAE; las pantallas pintan sus textos
(`valueText` y `rangeText` de `Metric`, `lengthText` de `Step`, `text` de `ZoneRow`, `time` de `PlanWeek`) y no formatean a mano.
Lo vigila la regla `formato-a-mano` (decisión 6 de Gabriel, 2026-12-09; R8 P12 y R7 P9).

| Qué | Se escribe | No |
|---|---|---|
| Miles | «6146», «12 500» (espacio fino que no se parte desde 10 000): `integerText`, `numberText` | «6.146», «12.500» |
| Sueño y tiempos largos | «6 h 51 min», «45 min», «2 h»: `sleepText`, `hoursMinutes`; entre la cifra y su unidad, espacio que no se parte (`NBSP`) | «6,8 h», «6 h 51» |
| Minutos y segundos | «4 min», «30 s», «1 min 40 s»: `minutesText`, `secondsText` | «4′», «30″», «1′40″» |
| Unidades | «kg», « /km», « /100 m», con espacio delante | «KG», «/100m» |

## Voz y textos

Brivel habla de tú, cálido y directo, como un compañero que sabe de entrenamiento y no presume de ello.

1. **De tú siempre.** Brivel habla en «tu» («tu semana», «tu rango»). La primera persona solo va en lo que dice el
   usuario: casillas («Lo he leído…»), botones en los que declara algo («La he hecho») y «Exportar/Borrar mis datos».
2. **Corto.** Una idea por frase. Botones de 1 a 3 palabras, y empiezan por un verbo en infinitivo. Los títulos van sin
   punto; las frases, con punto. Sin párrafos en las pantallas de uso; los textos legales, en bloques cortos.
3. **Sin jerga.** Ninguna sigla ni término técnico sin su versión llana delante. El término técnico va al tocar
   (glosario, `MoreInfo`). La lista está en «Siglas».
4. **Mayúsculas.** Solo al principio de la frase y en nombres propios. Nunca se escribe un texto en mayúsculas: si un
   título de grupo va en versalitas, lo pone el estilo y no el texto.
5. **Un verbo por acción.** Ver «Verbos» (en «Nombres y verbos»). Botón en infinitivo («Guardar»), estado en participio («Hecha») y aviso tras
   una acción con cosa y participio («Rutina guardada»).
6. **Errores: qué ha pasado y qué hacer.** «No se ha podido {acción}. {Qué hacer}.» Sin culpar, sin códigos, sin
   palabras internas (bytes, wellness, estado HTTP). Si no hay nada que hacer, dilo y di que no se ha perdido nada.
   Sin conexión: «Sin conexión: revisa tu internet y vuelve a intentarlo. Lo que hay en este dispositivo no se pierde.»
7. **Confirmar lo que no se puede deshacer:** título «¿Borrar {cosa}?», qué se pierde, «No se puede deshacer.» y un
   botón con el mismo verbo («Borrar»). Nunca «Sí», «Aceptar» ni «Vale».
8. **Vacíos:** qué irá ahí y qué ganas, más un botón que lo empiece. Que nunca pida algo que esa plataforma no puede
   hacer.
9. **Números y unidades:** una sola tabla en el núcleo; ver «Números y unidades» (decisión 6) y no se escriben a mano.
10. **Fechas:** «lunes 16 de noviembre» (con mayúscula solo al empezar la frase), «16 nov.» si falta sitio. Nunca
    AAAA-MM-DD a la vista: usa el selector de fecha del sistema.
11. **«Pulsa» para pulsar** (vale para dedo, ratón y teclado). «Toca» solo en el sentido de «te toca» («Hoy toca»).
12. **Dispositivo:** los textos del núcleo dicen «este dispositivo». Solo se dice «este navegador», «este móvil» o
    «este iPhone» cuando el texto es de una plataforma y la diferencia importa.
13. **Lo legal, en llano y exacto.** No prometas nada que no sea cierto en todos los casos (con la sincronización
    activada, los datos de salud viajan cifrados). Enlaza siempre la política.
14. **Salud: describe, no diagnostiques.** Di qué es el dato y qué hace Brivel con él. Lo médico, al médico.
15. **Para el lector de pantalla,** el nombre es el texto visible más su contexto («lunes, planificada»). Ningún
    carácter suelto («›», «✓») dentro de un nombre.

Nombres fijos (glosario): Entrenar sin rutina (botón) · Fuerza sin rutina (la sesión) · Tu rango · Tu tendencia ·
Carga acumulada · Fatiga · Frescura · Tus medidas · Tu material · Otros dispositivos · intervals.icu (en minúscula) ·
Garmin Connect™ · Apple Salud · Health Connect.

Lo vigilan `scripts/reglas.mjs` (`texto-rango-variante`, `texto-sigla-sola`, `texto-toca-boton`, `texto-vale`, `texto-etiqueta-como-clave`, `nombre-entreno-libre` y `formato-a-mano`).

## Movimiento

> Añadido el 2026-12-16 (T8.3, auditoría UX R4 §P-07, opción A). Los valores son los de la escala de Material 3, por
> conocimiento de la plataforma.

Tokens, los mismos nombres en las tres: web `--motion-*` en `:root` de `web/src/styles.css`, Android `Motion` en
`androidApp/.../Motion.kt` e iOS `enum Motion` en `iosApp/iosApp/Components.swift`. **Ningún tiempo suelto** en las
reglas (`movimiento-suelto-*` en `scripts/reglas.mjs`).

| Token | Valor | Uso |
|---|---|---|
| press | 100 ms | Estado pulsado: opacidad 0,8 y escala 0,98 (web `button:active`, iOS `PrimaryStyle`/`SecondaryStyle`; Android, la onda del sistema) |
| short | 200 ms | Desplegar (flecha de un pliegue), `MoreInfo` |
| medium | 300 ms | Cambio de subpantalla; bajar hasta una métrica |
| countdown | 250 ms, lineal | Anillo del descanso (el tic de 1 s de P-07 queda para T8.1) |
| ease | `cubic-bezier(0.2, 0, 0, 1)` | Curva estándar |

Las transiciones del sistema no se tocan: hojas, alertas, menús, `fullScreenCover` y el empuje de `NavigationStack` en iOS.
Lo propio es el cambio de subpantalla en la web y en Android; el cambio de pestaña no se anima en ninguna.

| | Web | Android | iOS |
|---|---|---|---|
| Subpantalla | View Transitions (`web/src/movimiento.ts`, mejora progresiva), empuja un 10 % y funde; a partir de 900 px solo funde. Cubre «‹» y el atrás y adelante del navegador; «Editar Hoy» y las pestañas, no | `Screens` (`AnimatedContent`): el mismo empuje; el gesto de atrás sigue al dedo (`PredictiveBackHandler` en `SubScreen`) | El del sistema, cuando las subpantallas sean un `NavigationStack` (UX-R10i-017: hoy son un `switch`, sin empuje) |
| Pulsar | `:active` con `--motion-press` | Onda de Material | `ButtonStyle` con `Motion.press` |

**«Reducir movimiento» se lee en un solo sitio por plataforma** y lo respeta todo lo propio: web `@media
(prefers-reduced-motion: reduce)` en `styles.css` (todos los `--motion-*` a 0 y `--press-scale` a 1; `movimiento.ts` lee
`--motion-medium` en vez de preguntar otra vez); Android `reduceMotion()` en `Motion.kt` (el ajuste «Quitar animaciones»);
iOS `Motion.reduce`. Con el ajuste no hay transición, ni escala al pulsar: queda la opacidad. Lo comprueba
`web/e2e/movimiento.spec.ts` y `MovimientoTest.kt`.

## Pantallas

- **Hoy:** título y fecha → objetivo → «Tu cuerpo hoy» (cómo estás o por qué toca la sesión, sin repetirla, y las tres
  preguntas dentro si falta el dato de hoy; UX T3) → sesiones (acciones: "La he hecho", enviar al reloj, "Detalles") →
  «¿Tienes reloj?» si no hay nada conectado → widgets (la semana de serie; cada uno abre su sitio desde su título).
- **Progreso:** Tu cuerpo (barras de rango) → Forma (estado y curva) → Actividad semanal (OMS) → tiempos previstos →
  últimos entrenamientos.
- **Calendario:** el mes y, debajo, el día elegido (hoy al abrir) con sus sesiones y acciones, sin hoja aparte: tocar
  días seguidos repasa la semana sin abrir y cerrar nada.
- **Días de descanso** (Hoy y Calendario, en los días que quedan de la semana): "Prefiero entrenar hoy" recalcula la
  semana con ese día disponible.
- **Perfil y bienvenida:** con los tokens y componentes; su reordenación (Perfil en secciones, un paso por pantalla)
  sigue pendiente del plan.
