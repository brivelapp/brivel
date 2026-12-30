#!/usr/bin/env bash
# Qué trabajos del CI hacen falta para este commit, en `clave=true|false` (los lee .github/workflows/build.yml). Lo que no
# pide un Mac ya se ha pasado en local antes de subir (scripts/comprobar.sh); aquí se evita repetir:
#   - un commit que ya salió en verde en otra rama, al fusionarlo en master (repetía más de 2 horas de iPhone, 2026-12-30)
#   - en una rama, lo que no toca: los Mac de GitHub son escasos (el 2026-12-02, horas de espera por una rama de documentos)
# Uso: scripts/que-probar.sh [rama] [base]   Con GH_TOKEN mira si el commit ya está probado.
set -euo pipefail
rama=${1:-$(git rev-parse --abbrev-ref HEAD)}
base=${2:-origin/master}
sha=$(git rev-parse HEAD)
if [[ $rama == master ]]; then
  verdes=$(gh run list --commit "$sha" -w build -s success --json headBranch -q '[.[] | select(.headBranch != "master")] | length' 2>/dev/null || echo 0)
  hace=$([[ ${verdes:-0} -gt 0 ]] && echo false || echo true)
  printf '%s=%s\n' ios "$hace" servidor "$hace" prototipo "$hace"
  exit
fi
cambia=$(git diff --name-only "$(git merge-base "$base" HEAD)" HEAD)
toca() { grep -qE "$1" <<< "$cambia" && echo true || echo false; }
echo "ios=$(toca '^(iosApp|shared)/|^\.github/workflows/build\.yml')"
echo "servidor=$(toca '^(server|web/public|web/vite\.config\.ts)')"
echo "prototipo=$(toca '^prototype/')"
