# Sistema de diseño Pulso — apps nativas

> **Estado:** en uso desde el 2026-10-29 · Sustituye a `DISENO_ATHLETIC_PRECISION.md` en las apps (la web prototipo
> sigue con el anterior). Elegido por Gabriel entre diez direcciones (`REVISION_FRONTEND_2026-10-29.md` §3).

Un compañero de salud y rendimiento: tonos de bosque y piel, formas suaves y frases cálidas. **El color dice cómo
estás** (verde bien, ámbar con cuidado, gris descanso) y sale de la misma decisión del motor que la sesión.
Misma identidad en Android e iOS; navegación, hojas, menús y campos de texto, los de cada sistema.

## Tokens

Fuente de verdad: `androidApp/.../Theme.kt` y `iosApp/iosApp/Components.swift` (mismos valores; si cambias uno, cambia
el otro). Modo claro y oscuro según el ajuste del móvil.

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

Sin morado. Radios: tarjeta 24, tarjeta de estado 20, pastilla de deporte 12, botones en cápsula. Relleno de tarjeta 18;
separación entre tarjetas 14; márgenes laterales 18.

## Tipografía

Empaquetada (sin peticiones a internet), licencia OFL: **Figtree** (400–800) para la interfaz e **IBM Plex Mono**
(400–600) para números (duraciones, tiempos, valores). Títulos de pantalla 26 ExtraBold; título de sesión 24
ExtraBold; secciones 15 Bold; texto 14–15. En iOS crecen con el tamaño de texto del sistema (`relativeTo`).

## Iconos

Trazo 1,8 sobre rejilla de 24, puntas redondas. Navegación e interfaz: Lucide (ISC). Deportes: propios (carrera,
caminar, fuerza) y Lucide (bici, olas). Mismo dibujo en Android (`res/drawable/ic_*.xml`) e iOS
(`Assets.xcassets`, SVG como plantilla). Nada de caracteres sueltos (✓, ◉, ‹) como iconos.

## Componentes (mismo nombre en las dos apps)

ScreenTitle · Module (tarjeta) · StateCard (cómo estás: icono, color y motivos) · SessionCard (pastilla de deporte,
duración, título llano, pasos con ZoneChip) · PrimaryButton/PrimaryStyle y SecondaryButton/SecondaryStyle ·
WeekDots (semana en círculos) · RangeBar (valor frente a tu rango) · ProgressLine · SportBadge · ReasonRow.

**Notice** (aviso común, UX T2, 2026-12-08; decisión 1 del director del 2026-12-05): todo lo que se dice tras una
acción, uno cada vez, abajo y por encima de lo pegado abajo. Fondo `text`, texto `bg`, radio 14, alto 48; la acción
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
