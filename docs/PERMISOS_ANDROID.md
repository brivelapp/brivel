# Permisos de Android que hay que justificar ante Google Play

Google Play no deja publicar una versión mientras un permiso sensible del manifiesto no tenga escrita su justificación en
Play Console. El 2026-12-23 la versión 368 se quedó parada por esto: al subir el AAB, la consola añadió un paso nuevo
(«Aplicaciones de salud → Permisos de datos de salud») con un campo por cada `android.permission.health.*`, y los textos
hubo que escribirlos a mano con la versión ya bloqueada.

Este archivo es el origen de esos textos: se copian de aquí a Play Console. La regla `permiso-de-salud-sin-justificar`
de `scripts/reglas.mjs` falla si el manifiesto gana un permiso de salud o un `FOREGROUND_SERVICE_*` que no esté aquí, así
que el aviso llega al escribir el código y no el día de publicar.

Cada texto dice **qué función concreta de la app usa el dato** y termina con la misma coletilla, que es lo que Google
pide ver: para qué se usa, que no se vende y que no se comparte.

## Health Connect

| Permiso | Justificación que se declara |
|---|---|
| `READ_DISTANCE` | Brivel lee la distancia de los entrenamientos que el usuario ya ha registrado con su reloj o con otra aplicación, para mostrarlos en su historial de actividades, marcar como hecha la sesión del plan del día y calcular su carga de entrenamiento. |
| `READ_EXERCISE` | Brivel lee los entrenamientos que el usuario ya ha registrado con su reloj o con otra aplicación (deporte, duración, fecha) para mostrarlos en su historial, marcar como hecha la sesión del plan del día y calcular su carga de entrenamiento, que es lo que ajusta el plan de los días siguientes. |
| `READ_STEPS` | Brivel muestra al usuario sus pasos del día anterior en la pantalla Hoy y su tendencia en la pantalla Progreso, como referencia de su actividad diaria fuera de los entrenamientos. |
| `READ_RESPIRATORY_RATE` | Brivel muestra al usuario su frecuencia respiratoria en reposo y su tendencia en la pantalla Progreso, junto al resto de sus datos de descanso, tal como la mide su reloj. Brivel no la interpreta ni da diagnósticos: solo la enseña. |
| `READ_BODY_FAT` | Brivel muestra al usuario su porcentaje de grasa corporal y su evolución en la sección de medidas corporales de la pantalla Progreso, junto a su peso, para que vea cómo cambia a lo largo de las semanas. |
| `READ_WEIGHT` | Brivel muestra al usuario su peso y su evolución en la sección de medidas corporales de la pantalla Progreso, y lo usa como dato del perfil para calcular la carga de sus entrenamientos. |
| `READ_SLEEP` | Brivel lee cuánto y cómo ha dormido el usuario la noche anterior para ajustar la sesión de entrenamiento de ese día: si ha dormido claramente menos de lo normal en él, la sesión de hoy se suaviza y la aplicación le explica por qué. También muestra la tendencia de su sueño en la pantalla Progreso. |
| `READ_VO2_MAX` | Brivel muestra al usuario el VO2 máximo que estima su reloj y su evolución en la pantalla Progreso, como referencia de su capacidad aeróbica. Brivel no lo calcula ni lo interpreta: solo lo enseña. |
| `READ_HEART_RATE` | Brivel lee el pulso registrado durante cada entrenamiento para repartir el tiempo por zonas de esfuerzo y calcular la carga de entrenamiento, que es lo que ajusta el plan de los días siguientes. El usuario ve ese reparto por zonas en el detalle de cada actividad. |
| `READ_HEART_RATE_VARIABILITY` | Brivel compara la media de siete días de la variabilidad del pulso del usuario con lo que es normal en él: si cae claramente por debajo de su rango habitual, la sesión de hoy pierde intensidad y la aplicación le explica por qué. También muestra su tendencia en la pantalla Progreso. |
| `READ_OXYGEN_SATURATION` | Brivel muestra al usuario la saturación de oxígeno en sangre que mide su reloj durante la noche y su tendencia en la pantalla Progreso, junto al resto de sus datos de descanso. Brivel no la interpreta ni da diagnósticos: solo la enseña. |
| `READ_RESTING_HEART_RATE` | Brivel compara el pulso en reposo del usuario con lo que es normal en él y le muestra esa tendencia en la pantalla Progreso. Si sube claramente por encima de su rango habitual, la sesión de hoy pierde intensidad y la aplicación le explica por qué. |
| `READ_HEALTH_DATA_HISTORY` | Brivel necesita los datos anteriores a los últimos treinta días porque todo lo que hace es comparar cada dato con lo que es normal en esa persona: el rango habitual de su sueño, de su pulso en reposo y de su variabilidad del pulso se calcula con su propio historial. Sin ese historial, la aplicación no puede decir si el dato de hoy es alto o bajo para él, y el ajuste del plan del día no funciona hasta pasados meses. |
| `WRITE_PLANNED_EXERCISE` | Solo «Enviar al reloj»: escribe la sesión planificada de hoy para que la vea el reloj; no escribe nada más. Play no pidió justificación para los permisos de escritura el 2026-12-23, pero queda aquí porque está en el manifiesto. |

Coletilla común, al final de cada uno:

> Solo se usa para funciones que el propio usuario ve dentro de la aplicación. No se usa para publicidad, no se vende y
> no se comparte con terceros.

## Servicio en primer plano

| Permiso | Qué se declara |
|---|---|
| `FOREGROUND_SERVICE_LOCATION` | Tipo `location`. Grabar una actividad con el GPS del móvil (Entrenar → Grabar con GPS) mientras la pantalla está apagada o el usuario está en otra app. Empieza solo cuando pulsa «Grabar» y termina con «Terminar y guardar». |

**Esto exige un vídeo y lo graba Gabriel.** De las opciones que da Play (compartir ubicación, navegación,
geoperimetraje, otro), la única honesta es **«Otro»**, y «Otro» pide un enlace de vídeo obligatorio. Guion: abrir Brivel
→ Entrenar → Grabar con GPS → aceptar el permiso → que se vea la notificación «Grabando» → bloquear y desbloquear la
pantalla → Pausar → Terminar y guardar. A YouTube como no listado, o a Drive con enlace público.

`FOREGROUND_SERVICE` a secas no pide declaración; la pide el tipo.

## Si añades un permiso

1. Añádelo al manifiesto.
2. Añade su fila aquí, con la función concreta que lo usa. `node scripts/reglas.mjs` falla hasta que esté.
3. Cópialo a Play Console la próxima vez que se suba una versión.
