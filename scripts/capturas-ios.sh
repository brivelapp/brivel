#!/usr/bin/env bash
# Láminas de las capturas de iOS del CI: una por pantalla con todos los tamaños (iPhone SE, SE con letra grande, Pro Max,
# iPad, iOS antiguo). Nació de «Compruébalo» (2026-11-27) y del dcea688 (2026-12-01): un arreglo de iOS que compilaba
# pero dejaba un hueco en pantalla. En iOS no hay «hecho» sin mirar estas láminas (skill verificar-brivel).
# Uso: scripts/capturas-ios.sh <id del CI | rama> [filtro]   p. ej. scripts/capturas-ios.sh master teclado
set -euo pipefail
cd "$(dirname "$0")/.."
run=${1:?uso: scripts/capturas-ios.sh <id del CI | rama> [filtro de pantallas]}
filtro=${2:-}
if [[ ! $run =~ ^[0-9]+$ ]]; then
  run=$(gh run list -b "$run" -L 1 -s success --json databaseId -q '.[0].databaseId')
  [[ -n $run ]] || { echo "No hay un CI en verde de esa rama: espera a que acabe o pasa el id" >&2; exit 1; }
fi
dir=ios-capturas/$run
[[ -d $dir/png ]] || gh run download "$run" -n ios-screenshots -D "$dir/png"
# El nombre es <aparato>-<pantalla>[-15s].png; la pantalla es lo que queda al quitar el aparato
aparatos='ipad-mini|ipad-pro-13|iphone-17-pro-max|iphone-se-texto-[a-z-]+-large|iphone-se|ios-[0-9.]+|[0-9]{3}'
# Solo las que llevan aparato delante; las sueltas (inicio, fuerza-dark…) van juntas en sueltas.jpg. Sin este filtro el
# grep de abajo no encontraba nada para ellas y set -e cortaba el bucle en silencio (2026-12-02: 2 láminas de 13).
pantallas=$(ls "$dir/png" | grep -E "^($aparatos)-" | grep -v -- '-15s\.png$' | sed -E "s/^($aparatos)-//; s/\.png$//" | sort -u | grep -- "$filtro" || true)
sueltas=$(ls "$dir"/png/*.png | grep -vE "/($aparatos)-[^/]*$" | grep -- "$filtro" || true)
[[ -n $pantallas || -n $sueltas ]] || { echo "Ninguna pantalla coincide con «$filtro»" >&2; exit 1; }
if [[ -n $sueltas ]]; then
  # shellcheck disable=SC2086
  montage -label '%t' -pointsize 14 $sueltas -resize 300x -tile 6x -geometry +8+8 -background '#222' -fill '#ddd' "$dir/sueltas.jpg"
  echo "$dir/sueltas.jpg"
fi
for p in $pantallas; do
  fotos=$(ls "$dir"/png/*.png | grep -E "/($aparatos)-$p\.png$")
  # shellcheck disable=SC2086
  montage -label '%t' -pointsize 14 $fotos -resize 300x -tile 6x -geometry +8+8 -background '#222' -fill '#ddd' "$dir/$p.jpg"
  echo "$dir/$p.jpg"
done
