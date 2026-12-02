#!/usr/bin/env bash
# ¿Hace falta el trabajo de iOS del CI (macOS, 60–90 min y Macs de GitHub escasos)? Sí en master, siempre, y en una
# rama si cambia lo que iOS compila: iosApp/ o shared/ (un cambio en build.yml o VERSION lo comprueba master al
# fusionar). Una rama de scripts o documentación no espera un Mac (capturas-ios esperó horas y perdió dos veces la máquina el 2026-12-02). Imprime true o false.
# Uso: scripts/toca-ios.sh [rama] [base]   (por defecto, la rama actual frente a origin/master)
set -euo pipefail
rama=${1:-$(git rev-parse --abbrev-ref HEAD)}
base=${2:-origin/master}
[[ $rama == master ]] && { echo true; exit 0; }
desde=$(git merge-base "$base" HEAD)
if git diff --name-only "$desde" HEAD | grep -qE '^(iosApp|shared)/'; then echo true; else echo false; fi
