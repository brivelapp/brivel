#!/usr/bin/env bash
# Todo lo que se puede comprobar sin un Mac, en este ordenador: reglas, núcleo con su cobertura, Android, servidor con sus
# ataques, web en un navegador y lo construido servido como en Cloudflare. El hook pre-push lo exige: así GitHub solo hace lo
# que aquí no se puede (iPhone, firmar y repartir). Unos 10 minutos. Uso: scripts/comprobar.sh
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME=${JAVA_HOME:-$HOME/.local/opt/jdk-21.0.12.1+1} ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
paso() { printf '\n\033[1m%s\033[0m  %s\n' "$1" "$(date +%T)"; }
sello="$(git rev-parse --git-common-dir)/comprobado"
limpio() { [[ -z $(git status --porcelain) ]]; }
limpio || echo "Hay cambios sin guardar: se comprueban, pero no cuentan para subir"

paso "Reglas"
node scripts/reglas.mjs --probar
node scripts/reglas.mjs
for f in scripts/*.sh scripts/git-hooks/*; do bash -n "$f"; done
python3 scripts/novedades.py > /dev/null

paso "Núcleo, su cobertura y Android"
./gradlew detekt :shared:koverVerifyJvm :shared:jsNodeTest :androidApp:testDebugUnitTest -q --console=plain
paso "Web y servidor"
[[ -d web/node_modules ]] || (cd web && npm ci --silent)
[[ -d server/node_modules ]] || (cd server && npm ci --silent)
(cd web && npm run core --silent && npx tsc --noEmit -p . && npm run build --silent)
./gradlew --stop > /dev/null  # deja memoria al navegador
(cd server && npm run types --silent && npm test --silent && npm audit --audit-level=high)
(cd web && npm audit --audit-level=high && CHANNEL=${CHANNEL:-chrome} npx playwright test --trace off --reporter=dot)
paso "Lo construido, servido como en Cloudflare"
node scripts/humo-local.mjs

limpio && { mkdir -p "$sello"; date -Is > "$sello/$(git rev-parse HEAD)"; }
paso "Todo bien"
