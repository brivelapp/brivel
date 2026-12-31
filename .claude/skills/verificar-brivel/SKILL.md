---
name: verificar-brivel
description: Verifica la web de Brivel de verdad, en un navegador, antes de dar algo por terminado o de proponer subirlo. Recorre todas las pantallas del mapa (web/e2e/mapa.ts) a 320, 375, 768 y 1280 px, saca capturas y apunta lo que se sale de ancho y lo que es difícil de pulsar. Úsala al acabar cualquier cambio que se vea en la web, antes de decir «hecho», antes de proponer un commit, push o publicación, y cuando Gabriel pida revisar o comprobar cómo se ve.
---

# Verificar Brivel (web)

Nada visible se da por terminado sin pruebas. Gabriel lo ha pedido muchas veces («compruébalo tú mismo», «haz una
captura y comprueba realmente cómo se ve», «revisa antes de subir»).

## 1. Lanzar

```bash
scripts/verificar-web.sh                    # todo: unos 30 s si el núcleo no cambió
scripts/verificar-web.sh --grep "375 px"    # un solo ancho
LETRA=2 scripts/verificar-web.sh             # con la letra del navegador al 200 %, a 320 y 1280 px
```

Desde la raíz del repo. El script pone `JAVA_HOME`, recompila el núcleo JS solo si `shared/src` cambió, construye la
web y lanza `web/e2e/verificar.spec.ts`. Si `rtk` deja la salida vacía, usa `rtk bypass scripts/verificar-web.sh`.

## 2. Leer el resultado

- Primero pasan las reglas (`scripts/reglas.mjs`): cada fallo dice el porqué, cómo arreglarlo y de qué corrección de
  Gabriel viene. Arregla la causa; no hay forma de saltarse una regla, y si una está mal, se corrige la regla.
- **Falla** si una pantalla del mapa no aparece, si hay errores en la consola, si algo se sale de ancho o de su caja,
  o si aparece un control de menos de 44 px o una lista con filas de distinta altura que no estaba en
  `web/e2e/pendientes/<ancho>.txt`. Esa lista es lo que ya había: solo puede menguar. Si arreglas uno, la prueba pide
  quitarlo; `PENDIENTES=1 scripts/verificar-web.sh` la reescribe (revisa el diff: solo debe quitar líneas).
- `web/verificacion/<ancho>/informe.md`: todo lo encontrado, pantalla a pantalla.
- `web/verificacion/<ancho>/<id>.png`: **mira con Read** las capturas de las pantallas que tocaste, al menos a 320 y a
  1280 px. El detector no ve la alineación, los tamaños desiguales entre elementos hermanos ni los textos que no se
  entienden, y ahí es donde Gabriel encuentra fallos (ver `docs/` y la regla de diseño Pulso).
- Esas capturas son de la pantalla recién abierta. **Lo que solo se ve al pulsar** (un formulario, un desplegable, una opción
  elegida) se captura aparte y se mira igual: `androidApp/build/verificacion/abiertos` y, en la web, tras pulsarlo.

## 3. Entregar

Al contar el cambio, enseña las pruebas, siempre estas cuatro:
1. **La orden y su resultado:** qué lanzaste y si pasó o falló (el resumen final del script o «N passed / N failed»).
2. **Las líneas del informe:** copia tal cual las de `informe.md` de las pantallas que tocaste, en cada ancho mirado.
3. **Las capturas:** la ruta de cada una que miraste y qué se ve en ella.
4. **Que no tocaste nada de más:** `git status --short` (solo deben salir tus cambios; `web/verificacion` está ignorado).

Si quedan hallazgos sin arreglar, dilo. No digas «funciona» sin haber pasado este paso.

## Mantener el mapa

`web/e2e/mapa.ts` es el mapa de funciones: nombre de cada pantalla, archivo que la pinta y cómo llegar. Si añades,
quitas o mueves una pantalla, cámbialo en el mismo commit. Si una función desaparece por un rediseño, la verificación
falla: o se recupera la función, o Gabriel confirma que se quita y se borra del mapa.

## Android

```bash
JAVA_HOME=~/.local/opt/jdk-21.0.12.1+1 ANDROID_HOME=~/Android/Sdk ./gradlew :androidApp:testDebugUnitTest --tests 'app.brivel.android.PantallasTest'
```

Dibuja la app de verdad en la JVM (Robolectric, sin emulador) a 320 dp, 360 dp, 360 dp con la letra al doble y 800 dp.
Capturas e `informe.md` en `androidApp/build/verificacion/<tamaño>/`; falla con textos que se cortan, palabras partidas
y controles de menos de 48 dp que no estén en `androidApp/verificacion-pendientes/<tamaño>.txt` (mismo trinquete que
la web; `PENDIENTES=1` la reescribe). El mapa de pantallas está al principio de `PantallasTest.kt`. Solo ve lo que cabe
en la primera pantalla de cada sección: lo de más abajo, con el emulador o en las capturas.

## iOS: siempre, antes de decir «hecho»

iOS solo compila en el CI, que saca capturas por tamaño (artefacto `ios-screenshots`). Con el CI de la rama en verde:

```bash
scripts/capturas-ios.sh <rama | id del CI> [filtro]   # p. ej. scripts/capturas-ios.sh teclado-listo teclado
```

Deja una lámina por pantalla con todos los aparatos (SE, SE con letra grande, 402, Pro Max, iPad mini y Pro, iOS más
antiguo) en `ios-capturas/<id>/<pantalla>.jpg` y mira cada una: solapes, huecos, textos partidos. Si el cambio toca una
pantalla sin captura, añádela al paso de capturas de `.github/workflows/build.yml` (como `-page`, `-sheet`, `-focus`).
Nació de «Compruébalo» (2026-11-27) y de dcea688 (2026-12-01): compilaba en verde y dejaba un hueco que solo se veía en
las capturas. A Gabriel se le mandan las láminas como archivo, no como ruta (suele estar en el móvil).

## Lo que no cubre todavía

iOS: nada falla solo con un solape; lo ve quien mira las láminas.
Ni el envío a Garmin ni intervals.icu: necesitan cuentas reales.
