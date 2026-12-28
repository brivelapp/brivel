#!/usr/bin/env python3
"""
La última entrada de NOVEDADES.md, que es lo que leen los testers en TestFlight y en Google Play.

    python3 scripts/novedades.py    la escribe; falla si no hay ninguna o si pasa del tope de Google Play
"""
import pathlib
import re
import sys

TOPE = 500  # Google Play; TestFlight admite 4000


def novedades(texto):
    entradas = re.split(r"^## .*$", texto, flags=re.M)[1:]
    ultima = entradas[0].strip() if entradas else ""
    if not ultima:
        sys.exit("NOVEDADES.md no tiene ninguna entrada («## fecha» y debajo el texto)")
    if len(ultima) > TOPE:
        sys.exit(f"La última entrada de NOVEDADES.md tiene {len(ultima)} caracteres y Google Play admite {TOPE}")
    return ultima


if __name__ == "__main__":
    print(novedades((pathlib.Path(__file__).parent.parent / "NOVEDADES.md").read_text(encoding="utf-8")))
