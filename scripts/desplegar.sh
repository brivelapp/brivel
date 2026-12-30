#!/usr/bin/env bash
# Publica la web y la API en brivel.app. Lo hace todo o nada: si algo falla antes, no publica; si falla ya en vivo, vuelve
# sola a la versión anterior. Uso: scripts/desplegar.sh (desde master, igual que en GitHub). Con --ensayo no publica.
set -euo pipefail
cd "$(dirname "$0")/.."
ensayo=${1:-}
paso() { printf '\n\033[1m%s\033[0m\n' "$1"; }

if [[ $ensayo != --ensayo ]]; then
  paso "1. Se publica exactamente lo que hay en master"
  git fetch -q origin master
  [[ -z $(git status --porcelain) ]] || { echo "Hay cambios sin guardar" >&2; exit 1; }
  [[ $(git rev-parse HEAD) == $(git rev-parse origin/master) ]] || { echo "Esto no es master de GitHub" >&2; exit 1; }
fi

paso "2. Construir desde cero"
export JAVA_HOME=${JAVA_HOME:-$HOME/.local/opt/jdk-21.0.12.1+1} ANDROID_HOME=${ANDROID_HOME:-$HOME/Android/Sdk}
# El número de compilación, el mismo que llevan las apps de ese commit: el de su ejecución del CI
if [[ $ensayo != --ensayo && -z ${GITHUB_RUN_NUMBER:-} ]]; then
  GITHUB_RUN_NUMBER=$(gh run list --commit "$(git rev-parse HEAD)" -w build --json number -q 'max_by(.number).number')
  [[ -n $GITHUB_RUN_NUMBER ]] || { echo "Ese commit no ha pasado por el CI: no hay número de versión" >&2; exit 1; }
fi
export GITHUB_RUN_NUMBER=${GITHUB_RUN_NUMBER:-1}
version="$(cat VERSION).$GITHUB_RUN_NUMBER"
[[ -d web/node_modules ]] || (cd web && npm ci --silent)
[[ -d server/node_modules ]] || (cd server && npm ci --silent)
(cd web && npm run core --silent && npm run build --silent)
./gradlew --stop > /dev/null

paso "3. Reglas, servidor y ataques, y la web en un navegador"
node scripts/reglas.mjs
(cd server && npm run types --silent && npm test --silent)
(cd web && CHANNEL=${CHANNEL:-chrome} npx playwright test --trace off --reporter=line)

paso "4. Lo construido, servido en local como en Cloudflare"
(cd server && node ../scripts/humo-local.mjs "$version")
[[ $ensayo == --ensayo ]] && { echo "Ensayo: todo bien; no se ha publicado nada"; exit 0; }

paso "5. Publicar la versión $version"
cd server
anterior=$(npx wrangler deployments list --json | node -e 'const d=JSON.parse(require("fs").readFileSync(0,"utf8")); console.log(d.at(-1).versions[0].version_id)')
echo "Si algo falla se vuelve a $anterior"
npm run deploy --silent

paso "6. Comprobarla en vivo"
# Los archivos nuevos tardan un poco en llegar a todos los centros de Cloudflare (2026-12-30: fallaba el primer minuto)
for intento in 1 2 3 4 5 6; do
  node ../scripts/humo.mjs https://brivel.app "$version" && { echo "Publicada: $version"; exit 0; }
  [[ $intento == 6 ]] || sleep 20
done
echo "Falla en vivo: se vuelve a la versión anterior" >&2
npx wrangler rollback "$anterior" --message "La $version no pasó la prueba de humo" --yes
sleep 20
node ../scripts/humo.mjs https://brivel.app || true
exit 1
