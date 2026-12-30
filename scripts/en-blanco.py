#!/usr/bin/env python3
"""Dice qué capturas PNG están en blanco (solo la barra de estado) y sale con 1 si hay alguna.

Con Xcode 27, el primer arranque en un simulador nuevo tarda unos 5 minutos y las primeras capturas salían vacías con el CI
en verde (52725991681, 2026-12-30). Una pantalla lisa se comprime a menos de 0,03 bytes por píxel; la más vacía de las de
verdad pasa de 0,036. Uso: scripts/en-blanco.py capturas/*.png
"""
import os
import struct
import sys


def en_blanco(ruta: str) -> bool:
    with open(ruta, "rb") as f:
        ancho, alto = struct.unpack(">II", f.read(24)[16:24])
    return os.path.getsize(ruta) / (ancho * alto) < 0.03


vacias = [r for r in sys.argv[1:] if en_blanco(r)]
if vacias:
    print("Capturas en blanco:", *vacias, sep="\n  ")
sys.exit(1 if vacias else 0)
