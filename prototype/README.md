# Prototipo de Brivel (congelado)

> La primera versión: backend en FastAPI y web en Next.js. Se conserva como referencia y sus tests siguen en el CI, pero
> Brivel es hoy lo que describe el [README principal](../README.md). Su motor en Python está congelado: los cambios del
> motor se hacen solo en `shared/`.

## Arrancar (desde la raíz del repositorio)

```bash
cd prototype && cp .env.example .env   # rellena JWT_SECRET y ENCRYPTION_KEY; cada usuario vincula su intervals.icu en la web
# Con Docker (Windows/WSL): backend en :8000 y web en :3000
docker compose up --build
# Sin Docker:
cd backend && python3 -m venv .venv && .venv/bin/pip install -e '.[dev]'
set -a && . ../.env && set +a && .venv/bin/uvicorn app.main:app --reload
```

Swagger UI: http://localhost:8000/docs

| Endpoint | Devuelve |
|---|---|
| `GET /state` | CTL, ATL, TSB, HRV, sueño, fase, objetivo y análisis de zona gris de la última actividad |
| `GET /plan/today` | Propuesta de hoy ajustada a tu estado |
| `GET /plan?days=14` | Plan de N días (solo hoy usa el estado real; se recalcula a diario) |
| `POST /health-plan` | Plan semanal sin fecha para ponerse en forma o ganar fuerza y músculo: gimnasio o peso corporal, solo o con caminar, correr, bici o natación ([`docs/proyecto/DISENO.md`](../docs/proyecto/DISENO.md)). El perfil va en la petición hasta que haya usuarios (Fase 1) |
| `POST /auth/register`, `POST /auth/login` | Cuenta con consentimiento explícito y separado para datos de salud y edad mínima de 14 años |
| `POST /auth/forgot`, `POST /auth/reset`, `POST /auth/verify`, `GET /me`, `POST /me/verify` | Recuperar la contraseña (enlace de 1 h, de un solo uso, cierra las demás sesiones; la respuesta no revela si la cuenta existe) y confirmar el email. Login limitado a 10 intentos por cuenta cada 15 min. Emails por SMTP (`.env.example`); sin SMTP se escriben en el log, solo para desarrollo |
| `PUT /me/profile`, `GET /me/plan` | Perfil guardado (objetivo, días, actividades, cribado del ACSM) y plan de la semana; la adherencia de cada bloque sale de las sesiones registradas |
| `GET /me/goals`, `POST /me/goals`, `PUT /me/goals/{id}`, `DELETE /me/goals/{id}` | Carreras objetivo creadas en la app (nombre, deporte, fecha, distancia, prioridad A/B/C, trail). Se copian al calendario de intervals.icu (RACE_A/B/C, `external_id` brivel-goal-…) y se borran con él. El plan de carrera elige entre estas y las del calendario: prioridad A > B > C y, a igual prioridad, la más cercana |
| `POST /me/week/move`, `POST /me/week/day`, `DELETE /me/week` | Mover una sesión a otro día, "no puedo este día" o "puedo entrenar": la semana se recalcula desde hoy; los días pasados no cambian |
| `POST /me/sessions`, `POST /me/readiness` | Marcar una sesión como hecha; estado del día sin reloj |
| `PUT /me/intervals`, `POST /me/plan/today/send` | Vincular intervals.icu una vez (clave cifrada con AES-256-GCM) y enviar al reloj las sesiones de hoy. Con `{"sport": …}`, solo la que vas a hacer: la planificada o una alternativa en otro de tus deportes (mismo trabajo aeróbico), que ocupa su sitio en el calendario |
| `GET /me/export`, `DELETE /me` | Exportar todos tus datos (RGPD art. 20) y borrar la cuenta (art. 17) |
| `GET /state`, `GET /plan`, `GET /plan/today` | Plan de carrera con la sesión del usuario y **su** cuenta de intervals.icu vinculada (401 sin sesión; 409 sin vincular). Nunca se usa una cuenta del servidor |
| `POST /plan/today/send` | Envía la sesión de hoy (o, con `{"sport": …}`, la alternativa que vas a hacer) al calendario de intervals.icu como entrenamiento estructurado; intervals.icu la pasa al reloj si tienes activada la sincronización (Garmin, Wahoo, Zwift). Reenviar la actualiza (`external_id` por día) |

## Frontend web (`prototype/web/`)

Next.js 16 + TypeScript + Tailwind CSS 4 con el sistema de diseño "Athletic Precision": pantallas **Hoy** (estado de
forma, sesión del día con estructura, RPE y alternativas, próximos días, última actividad con zonas) y **Plan**
(14 días con bottom sheet). Los datos se piden desde Server Components, así que el navegador no habla con el backend.

```bash
cd prototype/web && npm install
npm run dev                 # http://localhost:3000 (backend en :8000)
npm run gen:types           # regenera src/lib/api-types.ts desde el OpenAPI del backend
```

`BRIVEL_API_URL` cambia la URL del backend (por defecto `http://localhost:8000`).

## Tests

```bash
cd prototype/backend && .venv/bin/pytest
```

