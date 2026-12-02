#!/usr/bin/env bash
# Si un CI falló solo porque GitHub no encontró máquina («The job was not acquired by Runner… capacity constraints»),
# relanza sus trabajos fallidos. Lo llama .github/workflows/relanzar-sin-mac.yml al acabar cada CI; nació del
# 2026-12-02 (capturas-ios perdió el Mac dos veces). Un fallo de verdad (tests, compilación) no se relanza.
# Uso: scripts/relanzar-sin-mac.sh <id del CI> <intento> [--seco]   (--seco: solo dice qué haría)
set -euo pipefail
run=${1:?id del CI}; intento=${2:?intento}; repo=${GITHUB_REPOSITORY:-brivelapp/brivel}
trabajos=$(gh api "repos/$repo/actions/runs/$run/attempts/$intento/jobs" \
  -q '.jobs[] | select(.conclusion == "failure" or .conclusion == "cancelled") | .id')
sin_maquina=0; otros=0
for id in $trabajos; do
  if gh api "repos/$repo/check-runs/$id/annotations" -q '.[].message' | grep -q 'not acquired by Runner'; then
    sin_maquina=$((sin_maquina + 1))
  else
    otros=$((otros + 1))
  fi
done
echo "CI $run, intento $intento: $sin_maquina sin máquina, $otros fallos de verdad"
# Solo si todo lo que falló fue por falta de máquina: un fallo de verdad tiene que verlo una persona
if [[ $sin_maquina -gt 0 && $otros -eq 0 ]]; then
  [[ ${3:-} == --seco ]] && { echo "relanzaría"; exit 0; }
  gh run rerun "$run" --failed -R "$repo"
  echo "relanzado"
fi
