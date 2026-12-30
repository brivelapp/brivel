# Brivel

Planes de entrenamiento gratis y de código abierto que se adaptan a tu semana, tu sueño y tu pulso: carrera, bici,
natación y fuerza. En Android, iPhone y la web: [brivel.app](https://brivel.app).

- **Decide y explica:** propone qué hacer hoy, con el motivo de cada decisión. También puedes entrenar por tu cuenta.
- **Con fecha o sin ella:** prepara una carrera, ponte en forma o gana fuerza y músculo.
- **Tus datos son tuyos:** el motor corre en tu dispositivo y no hace falta cuenta. La sincronización es opcional y va
  cifrada de extremo a extremo ([`docs/SINCRONIZACION.md`](docs/SINCRONIZACION.md)).
- **Usa lo que ya mides:** Apple Salud, Health Connect e [intervals.icu](https://intervals.icu); sin reloj, por sensaciones.

**Compromiso:** Brivel es y será gratis, **sin niveles de pago, sin anuncios y sin notificaciones comerciales**.
Ninguna función se bloquea para empujar a pagar. Se revisa en cada versión ([`docs/CUMPLIMIENTO.md`](docs/CUMPLIMIENTO.md), punto 9).

Brivel no da consejo médico.

## Qué hay en el repositorio

| Carpeta | Qué es |
|---|---|
| `shared/` | El núcleo, en Kotlin Multiplatform: el motor de entrenamiento, la conexión con intervals.icu, la sincronización y el estado de cada pantalla. Lo usan las tres apps |
| `androidApp/` | App de Android (Jetpack Compose) |
| `iosApp/` | App de iPhone (SwiftUI). El proyecto de Xcode se genera con XcodeGen (`iosApp/project.yml`) |
| `web/` | App web (React y Vite), con el núcleo compilado a JavaScript |
| `server/` | Cloudflare: los archivos de la web y un Worker con D1 que guarda la copia cifrada de quien sincroniza |
| `docs/` | Visión, motor, diseño, cumplimiento y publicación |
| `scripts/` | Reglas del código, verificación con capturas y publicación |
| `prototype/` | El primer prototipo (FastAPI y Next.js), congelado: [`prototype/README.md`](prototype/README.md) |

Las tres apps tienen las mismas pestañas: Hoy, Calendario, Entrenar, Progreso y Perfil.

## Compilar y probar

Hace falta JDK 21, el SDK de Android (compileSdk 37) y Node 24. Desde la raíz:

```bash
./gradlew :shared:jvmTest                 # tests del núcleo y validación del motor (docs/proyecto/VALIDACION.md)
./gradlew :androidApp:assembleDebug       # APK de depuración en androidApp/build/outputs/apk/debug/

# Web: primero el núcleo en JavaScript
./gradlew :shared:jsBrowserProductionLibraryDistribution
(cd web && npm ci && npm run dev)

# Servidor: tests contra una base de datos local nueva
mkdir -p web/dist && (cd server && npm ci && npm test)

node scripts/reglas.mjs                   # las reglas del código que se comprueban solas
scripts/verificar-web.sh                  # todas las pantallas de la web a cuatro anchos, con capturas
scripts/comprobar.sh                      # todo lo que no pide un Mac; el hook lo exige antes de subir
```

iOS solo compila en macOS; lo hace el CI ([`.github/workflows/build.yml`](.github/workflows/build.yml)) cuando cambia
algo que le afecta. Cada ejecución deja como artefactos la APK (`brivel-debug-apk`) y las capturas de la web y Android; las de
iOS (`ios-screenshots`), cuando compila iOS.

## El motor

Determinista y documentado, con sus fuentes, en [`docs/MOTOR_ENTRENAMIENTO.md`](docs/MOTOR_ENTRENAMIENTO.md):

- Carga por frecuencia cardiaca, potencia, ritmo de natación, fuerza y esfuerzo percibido (RPE).
- Ajuste del día según la fatiga, la variabilidad del pulso (HRV), el sueño y los días seguidos.
- Periodización hacia una carrera, con semanas 3+1, o bloques continuos si no hay fecha.
- Catálogo de sesiones de carrera (de 5K a ultra, y trail), ciclismo, natación y triatlón, y biblioteca de fuerza.

Lo marcado `[Inferencia]` en `shared/src/commonMain/kotlin/app/brivel/engine/` no tiene evidencia publicada (§11.2).

## Documentación

[Visión](docs/VISION.md) · [Diseño «Pulso»](docs/DISENO_PULSO.md) · [Memoria del proyecto](docs/proyecto/MEMORIA.md) ·
[Publicar](docs/PUBLICAR.md) · [Permisos de Android](docs/PERMISOS_ANDROID.md) · [Novedades](NOVEDADES.md) ·
[Para agentes](AGENTS.md)

## Licencia

Copyright (C) 2026 Gabriel Miralles Alvarez.

Brivel es software libre bajo la [GNU Affero General Public License v3.0](LICENSE) (`AGPL-3.0-only`).
Puedes usarlo, estudiarlo, modificarlo y redistribuirlo; si ofreces una versión modificada como servicio
en red, debes publicar su código fuente bajo la misma licencia. Componentes de terceros: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
