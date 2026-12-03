---
name: revisar-cambio
description: Revisión de ingeniería de cada cambio de Brivel antes de subirlo (arquitectura, calidad, seguridad, rendimiento, pruebas y documentación), con el criterio del prompt de auditoría de Gabriel. Obligatoria antes de cada git push (el hook pre-push la exige) y antes de proponer fusionar. Arregla en la misma rama lo rápido y seguro, y deja la constancia en .git/revision/<sha>.md.
---

# Revisar un cambio

Gabriel pidió el 2026-12-02 que su prompt de auditoría (pegado el 2026-11-23: «Principal Software Engineer… auditar,
optimizar y mejorar… nivel producción») se aplique **cada vez que hay cambios**, no solo en auditorías sueltas. Esta
skill es ese prompt aplicado al diff de la rama. El hook `scripts/git-hooks/pre-push` no deja subir un commit sin su
`.git/revision/<sha>.md`.

## Reglas de siempre (del prompt)

1. **No rompas nada:** se mantienen el comportamiento, las firmas públicas, el formato de datos (`SCHEMA`) y los
   números del motor (goldens). Un cambio incompatible solo con motivo escrito.
2. **Acotado:** nada de refactors cosméticos ni dependencias nuevas sin necesidad; lo grande se propone, no se cuela.
3. **Con pruebas:** cada hallazgo con su archivo:línea; si falta contexto, dilo.
4. **Seguridad primero:** ningún secreto en el código, en el log ni en un mensaje.

## 1. Qué mirar

`git diff --stat origin/master...HEAD` y `git diff origin/master...HEAD`. Para cada archivo cambiado, y para lo que lo
llama, repasa:

- **Arquitectura:** ¿la lógica nueva está en el núcleo (`shared/`) y no repetida en las tres apps? ¿responsabilidades
  mezcladas, duplicación, funciones que crecen sin control (detekt avisa de la anidación)?
- **Calidad y errores:** nombres claros; errores con contexto y en español para el usuario; nada tragado en silencio
  (`runCatching` sin motivo, `catch {}`); validación en las fronteras (servidor, Health Connect, intervals.icu, FIT/GPX).
- **Seguridad:** entradas validadas y con tope; tokens en el almacén seguro; nada sensible en URLs, logs ni
  exportaciones; permisos mínimos (Health Connect, OAuth, CI); dependencias nuevas sin avisos (`npm audit`).
- **Rendimiento:** trabajo repetido en cada render o en cada `version`; listas sin tope; red sin `timeout`; el hilo
  principal libre (iOS `runAsync`, Android corrutinas); peso de la web (`web/dist/assets`).
- **Pruebas:** cada cambio de comportamiento con su test (núcleo en `jvmTest`, web en `e2e`, servidor en `server/test`),
  incluido el caso límite; que el test falle si se rompe lo que protege.
- **Documentación y DX:** comentarios con el porqué en lo no obvio; `docs/` o `AGENTS.md` si cambia cómo se usa algo.

Y lo de siempre, que ya comprueban solos: `node scripts/reglas.mjs`, `./gradlew detekt`, los tests, la skill
`verificar-brivel` si se ve en la web y `scripts/capturas-ios.sh` si toca iOS.

Si el diff toca la interfaz (`web/src`, `androidApp/src/main`, `iosApp/iosApp`), pasa también la skill `equipo-diseno`
en **modo cambio** y deja su puntuación en la constancia de la revisión.

## 2. Arreglar o proponer

- **Rápido y seguro** (alto impacto, poco riesgo): arréglalo en la misma rama, con su prueba, antes de seguir.
- **Estructural o con riesgo:** no lo hagas aquí; apúntalo en «Pendientes» con gravedad y propuesta.
- Si un hallazgo podría repetirse, conviértelo en regla o prueba (skill `recordar-correcciones`, paso 4).

## 3. Dejar constancia

Crea `$(git rev-parse --git-common-dir)/revision/<sha completo de HEAD>.md` (dentro de `.git`: no se sube y la
comparten los worktrees, como `~/proyectos/brivel-ciclos`):

```markdown
# Revisión de <rama> @ <sha corto> (<fecha>)
Diff: <archivos> archivos, +<n> −<m> frente a origin/master <sha corto>
| Gravedad | Área | Hallazgo (archivo:línea) | Qué se hizo |
|---|---|---|---|
Pendientes: <lo que queda, o «ninguno»>
Comprobado: <órdenes que pasaron>
```

Si arreglas algo y haces commit, el sha cambia: revisa solo el commit nuevo y escribe el archivo del nuevo HEAD.
Un commit sin hallazgos también lleva su archivo («sin hallazgos», y qué miraste).

Al entregar a Gabriel, resume la tabla (gravedad, hallazgo y arreglo) y los pendientes en dos o tres líneas.
