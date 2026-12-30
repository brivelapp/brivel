# Evaluación de impacto (EIPD): conexión con Garmin Connect

**Estado:** aprobada por Gabriel, responsable del tratamiento, el 2026-11-07 (borrador del 2026-11-04, revisado el mismo día contra el código y las fuentes). Preparado por
Claude a partir del apartado 5 de la política de privacidad (`web/public/privacidad.html`) y del código del relevo
(repositorio privado `brivel-garmin`). Completa la EIPD de la sincronización (`EIPD_SINCRONIZACION.md`), que sigue
vigente para la copia cifrada. Se puede pasar a Gestiona EIPD de la AEPD, que sigue los mismos apartados.

**Revisión del 2026-12-30 (texto de la política aprobado por Gabriel ese día):** llega un dato nuevo, el **fichero de cada
actividad**, con el recorrido por GPS y la altitud si el reloj los graba. Es un dato de **ubicación** y puede revelar el
domicilio o el trabajo. Cambian los datos que llegan (apartado 2), el ciclo de vida (paso 4) y los riesgos (G16). El
servidor descarga el fichero una sola vez, lo cifra en memoria como los demás envíos y lo borra al descargarlo el
dispositivo; el recorrido no se sincroniza. Sube la versión de la política (v8) y Garmin queda en pausa en cada
dispositivo hasta que se acepta. Hoy solo lo usa Gabriel.

**Revisión del 2026-11-19 (aprobada por Gabriel el 2026-11-19):** lo que llega de Garmin, el cifrado, el plazo y el
proveedor no cambian. Cambia dónde se enseñan y para qué se usan, siempre en el dispositivo:
- Pantallas nuevas con datos de Garmin desde el 2026-11-15: actividades (lista y ficha), material (kilómetros por
  actividad), medallas y más datos de salud (fases del sueño, estrés medio del día, grasa corporal), todas con la
  atribución «Garmin [modelo]» o «En parte con datos de Garmin». Desde el 2026-11-18, «¿Cómo fue tu carrera?» en Hoy
  (distancia y ritmo de la última carrera, con «Garmin [modelo]» desde el 2026-11-19) y los ritmos de quien empieza,
  que salen de sus carreras, también de las de Garmin.
- La valoración de cada carrera (fácil, normal o dura) se guarda con el identificador de la actividad, también de las de
  Garmin, y viaja en la copia cifrada (EIPD de la sincronización).
- Al reloj irán más ejercicios de fuerza con su equivalente de Garmin (tabla del relevo ampliada): es el mismo tipo de
  dato que ya salía (ejercicio y peso de cada paso).
El riesgo no cambia: los datos siguen sin poder leerse en el servidor y no salen del dispositivo para otros fines.

**Revisar** cada vez que cambie lo que llega de Garmin (permisos nuevos), el cifrado, el plazo, el proveedor o lo que se
manda al reloj, y antes de abrir la conexión a otras personas.

## 1. Por qué hace falta

Se cumplen al menos dos criterios de la lista de la AEPD (art. 35.4 del RGPD), igual que en la sincronización:

- **Categorías especiales de datos (art. 9):** actividades con pulso, ritmo y potencia; pulso en reposo, estrés, sueño y
  variabilidad de la frecuencia cardiaca.
- **Datos de ubicación:** el recorrido por GPS de cada actividad, desde el 2026-12-30.
- **Observación sistemática a través de dispositivos y apps:** el reloj manda datos cada día, sin que el usuario haga
  nada.
- **Probablemente, combinación de datos de responsables distintos:** los de Garmin se juntan con los de Apple Salud o
  Health Connect y con los de Brivel para adaptar el plan [Inferencia: la combinación ocurre en el dispositivo].

Fuente: AEPD, «Listas de tipos de tratamientos de datos que requieren EIPD (art. 35.4)», consultada el 2026-10-30. La combinación de registros de responsables distintos es el criterio 8 según el anexo de la Junta de Andalucía que reproduce la lista (consultado el 2026-11-04; falta comprobarlo en el PDF de la AEPD).

## 2. Descripción del tratamiento

| | |
|---|---|
| **Responsable** | Gabriel Miralles Alvarez (persona física), `hola@brivel.app`. Proyecto sin ingresos |
| **Encargado** | Cloudflare, Inc. (Workers y D1), con su Anexo de Tratamiento de Datos v6.4 |
| **Otros responsables** | Garmin trata los datos en Garmin Connect como responsable independiente, según su política. Brivel recibe los datos por su programa de desarrolladores |
| **Finalidad** | Enseñar al usuario sus propios datos de Garmin, adaptar su propio plan y mandar a su reloj las sesiones que planifique. Nada más: ni publicidad, ni perfiles, ni entrenar o evaluar modelos de IA |
| **Base legal** | Consentimiento explícito, aparte de las condiciones (arts. 6.1.a y 9.2.a), que se da al conectar en Perfil y en la pantalla de permisos de Garmin. Se guarda la fecha y la versión (`2026-12-30.8` desde la política v8; antes `2026-11-04.5` y `2026-11-03.4`). Si la versión aceptada es anterior, no se descarga nada hasta aceptar la nueva. Límite de peticiones por IP: interés legítimo (art. 6.1.f) |
| **Interesados** | Usuarios de 14 años o más que conectan Garmin. Es opcional. Hoy, solo Gabriel |
| **Datos que llegan** | Los que el usuario permita en Garmin: actividades (deporte, fecha, duración, distancia, pulso, ritmo, potencia, vueltas, modelo del reloj) y el fichero de cada una, con el recorrido por GPS y la altitud si el reloj los graba, resúmenes diarios (pasos, pulso en reposo, estrés), sueño (con sus fases), variabilidad cardiaca, peso y grasa corporal. Desde el 2026-11-15 el relevo deja pasar también el estrés medio del día, las fases del sueño y la grasa corporal, que venían en los mismos resúmenes y antes se descartaban (revisión pendiente de que Gabriel la apruebe) |
| **Datos que salen** | Sesiones mandadas al reloj: nombre, descripción, deporte, fecha y pasos (duración, objetivo de pulso, ritmo o potencia, ejercicio y peso). El servidor no las guarda |
| **Datos que se leen de paso** | Al mandar una sesión, las sesiones programadas ese día en el calendario de Garmin Connect, solo para borrar la que Brivel mandó antes del mismo deporte. Ni se guardan ni salen del relevo |
| **Qué guarda el servidor** | Identificador de usuario de Garmin (sin nombre ni email); tokens de Garmin cifrados con una clave del servidor (AES-256-GCM); clave pública X25519 del dispositivo; SHA-256 del token del buzón; permisos dados; fechas de alta, de caducidad y de la última vez que un dispositivo abrió el buzón; envíos cifrados para el dispositivo con su fecha y tamaño. Durante los 15 minutos de la conexión: el `state`, el verificador PKCE y la clave pública |
| **Dónde** | D1 `brivel-garmin` con jurisdicción UE, creada el 2026-11-03. Los Workers pueden ejecutarse fuera de la UE |
| **Transferencias** | A EE. UU. (Cloudflare, Inc.): Marco de Privacidad de Datos UE-EE. UU. y, si cae, cláusulas contractuales tipo. Las sesiones al reloj van a Garmin, que para usuarios de fuera de EE. UU. es Garmin Ltd. (Suiza), país con decisión de adecuación de la Comisión Europea [Inferencia: según la política de privacidad global de Garmin; confirmar en la versión europea]. Lo que Garmin haga después con ellas (por ejemplo, en EE. UU.) es tratamiento suyo, con sus propias garantías |
| **Plazo** | Cada envío, hasta que un dispositivo lo descarga y lo confirma, o 30 días (tarea diaria). Tokens y conexión, hasta desconectar desde Brivel o desde Garmin Connect (al momento). Si ningún dispositivo abre el buzón en 12 meses, la tarea diaria avisa a Garmin y borra la conexión, los tokens y lo pendiente (G8). El historial de D1 (Time Travel) los conserva hasta 7 días más. En el dispositivo, como el resto de sus datos |

### Ciclo de vida

1. El usuario acepta en Perfil la casilla del consentimiento (sin marcar, aparte de las condiciones, con la edad mínima).
2. El dispositivo crea un par de claves X25519 y manda solo la pública al relevo, que le devuelve la dirección de Garmin
   (OAuth 2.0 con PKCE) y un `state` aleatorio.
3. El usuario elige los permisos en Garmin. El relevo canjea el código (el secreto de Brivel solo está en el servidor),
   guarda los tokens cifrados y crea un buzón. El dispositivo recoge el token del buzón una sola vez con su `state`.
4. Garmin empuja los datos al relevo. El relevo responde enseguida y, en memoria, convierte el envío al formato de
   Brivel y lo cifra con la clave pública del dispositivo (X25519 con clave efímera, HKDF-SHA256, AES-256-GCM). Solo
   guarda el resultado cifrado. El fichero de cada actividad lo descarga el relevo de Garmin una sola vez y sigue el
   mismo camino: en memoria, cifrado y borrado al entregarlo. Lo que llega de usuarios no conectados se descarta.
5. El dispositivo descarga su buzón al abrir la app o al volver a ella, descifra y confirma lo descargado, que se borra.
6. Con la sincronización activa, la clave privada y el token del buzón viajan dentro de la copia cifrada, así que
   cualquier dispositivo del usuario puede descargar. No salen al exportar. El recorrido no entra en esa copia: se
   queda en el dispositivo que lo descargó.
7. Al desconectar (Perfil, desde cualquier dispositivo, o quitando el permiso en Garmin Connect), el relevo avisa a
   Garmin y borra la conexión, los tokens y los envíos pendientes.

## 3. Necesidad y proporcionalidad

- **Opcional:** la app funciona igual sin Garmin, con Apple Salud, Health Connect o intervals.icu, o sin ninguno.
- **Necesidad del servidor:** Garmin solo entrega los datos a un servidor, no al móvil. El relevo es el mínimo que lo
  permite: no calcula nada con ellos.
- **Minimización:** sin nombre ni email; el identificador de Garmin es seudónimo para Brivel. El usuario elige los
  permisos en Garmin y los puede cambiar. Se descarta lo que llega de quien no está conectado. Las sesiones al reloj no
  se guardan.
- **Cifrado para el dispositivo:** Brivel y Cloudflare no pueden leer los envíos guardados.
- **Información:** política de privacidad v8 (2026-12-30), apartado 5, que también cuenta el recorrido, la lectura del calendario y el borrado a los 12 meses, enlazada desde la casilla del consentimiento. Atribución de
  Garmin en cada dato («Garmin [modelo]»), como piden sus normas de marca.
- **Derechos:** desconectar borra todo lo del servidor al momento. Acceso, portabilidad y supresión de lo descargado:
  en el dispositivo (exportar y borrar). Sin el dispositivo, el responsable no puede leer los envíos.
- **Plazos:** cortos. Un envío vive horas (hasta que se abre la app) o, como mucho, 30 días. Una conexión abandonada, 12 meses.

## 4. Riesgos y medidas

Probabilidad e impacto: bajo, medio o alto. «Inherente» es el riesgo sin medidas; «residual», con las medidas que ya
están en el código.

| # | Amenaza | Inherente | Medidas | Residual |
|---|---|---|---|---|
| G1 | Acceso a la base de datos del relevo (brecha en Cloudflare o en la cuenta del responsable) | Alto | Envíos cifrados para el dispositivo; tokens cifrados con una clave que no está en la base de datos; token del buzón guardado como SHA-256; sin nombre ni email | Bajo |
| G2 | **Cuenta de Cloudflare del responsable comprometida:** quien la controla puede cambiar el relevo para guardar en claro lo que llega o usar los tokens para pedir datos a Garmin | Alto | Verificación en dos pasos en Cloudflare y GitHub (2026-11-02); despliegue manual por el responsable; repositorio privado; ningún token en el código | Medio-bajo. A diferencia de la sincronización, el servidor ve los datos en claro un instante al llegar: el cifrado no protege de un relevo modificado |
| G3 | Los datos se ven en claro en el servidor mientras se cifran | Medio | Solo en memoria, sin guardar antes; sin registrar cabeceras ni cuerpos; sin Workers Logs ni analítica | Bajo |
| G4 | Envíos falsos que no vienen de Garmin (meter datos falsos en el plan de alguien) | Medio | Solo se aceptan desde las direcciones de Garmin y con el Client ID de Brivel; límite de tamaño por la cabecera `Content-Length` (un envío sin ella no se limita, pero solo puede venir de Garmin); lo que no es de un usuario conectado se descarta | Bajo |
| G5 | Robo del token del buzón (descargar los envíos de otro) | Medio | Token aleatorio de 256 bits, entregado una sola vez y guardado como SHA-256; aun con él, los envíos van cifrados para la clave privada del dispositivo | Bajo |
| G6 | Robo de la clave privada o del token en el dispositivo, o en la copia sincronizada | Medio | Almacén seguro del sistema; la copia sincronizada va cifrada de extremo a extremo; no salen al exportar; desconectar los invalida para todos los dispositivos | Medio-bajo |
| G7 | Tokens de Garmin robados del servidor | Alto | Cifrados con `GARMIN_TOKEN_KEY` (secreto del Worker, fuera de la base de datos y del código); el de acceso caduca pronto y Garmin rota el de refresco; se borran al desconectar | Bajo (salvo G2) |
| G8 | Conservación de más (envíos olvidados, conexiones abandonadas) | Medio | Borrado al descargar; tarea diaria que borra lo de más de 30 días y lo pendiente de más de 15 minutos; Garmin avisa al quitar el permiso y se borra al momento. Quien borra la app sin desconectar: tras 12 meses sin que ningún dispositivo abra el buzón, la tarea diaria avisa a Garmin y lo borra todo (2026-11-04, con test); hasta entonces sus envíos se cifran y se borran a los 30 días sin que nadie los lea | Bajo |
| G9 | Los metadatos revelan hábitos (hora y tamaño de cada envío) | Bajo | Solo fecha y tamaño, sin contenido legible; vida corta | Bajo |
| G10 | Garmin cambia o retira el acceso | Bajo | Lo descargado sigue en el dispositivo; la app funciona sin Garmin | Bajo |
| G11 | Uso para fines que no son del usuario (publicidad, IA, venta) | Medio | Prohibido por la política; el responsable no puede leer los envíos | Bajo |
| G12 | Menores de 14 años | Medio | Declaración de edad al conectar | Medio-bajo (no se puede verificar) |
| G13 | Transferencias fuera de la UE | Medio | D1 en la UE; Marco de Privacidad UE-EE. UU. y cláusulas tipo; datos guardados cifrados | Bajo |
| G15 | Lectura del calendario de Garmin al mandar una sesión | Bajo | Solo el día de la sesión y solo para encontrar la de Brivel; nada se guarda ni sale del relevo | Bajo |
| G16 | El recorrido revela el domicilio, el trabajo o los horarios | Alto | Solo en memoria hasta cifrarlo para el dispositivo; borrado al descargarlo o a los 30 días; no se sincroniza ni se enseña sobre mapas de terceros; el usuario puede quitar el permiso de actividades en Garmin o desconectar | Medio-bajo (salvo G2) |
| G14 | Una sesión mal formada llega al reloj (riesgo físico al entrenar) | Bajo | Los pasos salen del mismo plan que ve el usuario en Hoy; el reloj enseña la sesión antes de empezar; aviso de salud en el primer uso | Bajo |

## 5. Consulta y asesoramiento

No hay delegado de protección de datos (no es obligatorio: ver `REGISTRO_ACTIVIDADES.md`), así que no hay su asesoramiento del art. 35.2. No se ha recabado la opinión de los interesados (art. 35.9, «cuando proceda»): hoy el único usuario es el responsable [Inferencia: procede hacerlo, por ejemplo con una nota en la versión de prueba, antes de abrir la conexión a otras personas].

## 6. Conclusión

Con las medidas descritas, el riesgo residual es **bajo o medio-bajo** en todos los casos. El mayor en impacto es G2: el relevo ve
los datos un instante al llegar, así que la seguridad de la cuenta de Cloudflare del responsable es la medida clave. No
hace falta la consulta previa a la AEPD (art. 36), que es para riesgo residual alto [Inferencia: según el art. 36.1].

Antes de abrir la conexión a otras personas: probarla en un iPhone y un Android reales. Hecho: aprobar esta EIPD (2026-11-07) y que `hola@brivel.app` reciba y envíe correo.
