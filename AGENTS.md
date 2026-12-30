# Para agentes (Claude, Cursor, Codex…)

Corto a propósito: lo que se puede comprobar solo, se comprueba en el código y en el CI, no aquí.

- **Qué es Brivel y hacia dónde va:** `docs/VISION.md` manda. Motor: `docs/MOTOR_ENTRENAMIENTO.md`; diseño: `docs/DISENO_PULSO.md`.
- **Dónde está cada pantalla:** web en `web/e2e/mapa.ts`; Android al principio de
  `androidApp/src/test/kotlin/app/brivel/android/PantallasTest.kt` (nombre, archivo y cómo llegar).
- **Antes de decir que algo está hecho**, si se ve en la web: skill `.claude/skills/verificar-brivel`
  (`scripts/verificar-web.sh`) y mirar las capturas; si toca iOS, `scripts/capturas-ios.sh <rama>` con el CI en verde y
  mirar las láminas. Se entrega con pruebas, no con un resumen del diff.
- **Reglas:** `scripts/reglas.mjs`, `web/e2e/verificar.spec.ts` y `./gradlew detekt` (Kotlin, `config/`) fallan con el porqué y cómo arreglarlo. Si te
  corrigen algo que podría volver a pasar, conviértelo en una regla o una prueba ahí, no en una línea de este archivo.
- **Diseño (UX/UI):** skill `.claude/skills/equipo-diseno`: auditoría completa con un equipo de subagentes, o modo
  cambio en cada cambio que toque pantallas (lo pide `revisar-cambio`).
- **Mantenimiento** (errores, vulnerabilidades, deuda): skill `.claude/skills/mantenimiento-brivel`
  (`scripts/mantenimiento.sh`). Una cosa por rama, reproducida con una prueba antes de arreglarla.
- **El motor:** sus números no cambian sin que pasen la validación y los goldens (`./gradlew :shared:jvmTest`).
- **Revisión de cada cambio:** antes de cada `git push`, la skill `.claude/skills/revisar-cambio` (arquitectura, calidad,
  seguridad, rendimiento, pruebas, documentación) sobre el diff; el hook `scripts/git-hooks/pre-push` no deja subir un
  commit sin su `.git/revision/<sha>.md` (actívalo una vez con `scripts/instalar-hooks.sh`).
- **Antes de subir:** `scripts/comprobar.sh`, todo lo que no pide un Mac (unos 10 min); el hook no deja subir sin él. Desplegar
  la web, solo con `scripts/desplegar.sh`.
- **Ramas:** una por cambio; a `master` solo con el CI en verde. Nunca `git commit -a`: añade los archivos por nombre.
- **Fuera del repo:** desplegar, publicar versiones, subir a `master` o escribir a terceros solo cuando el dueño lo
  pide en ese momento.
