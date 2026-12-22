"""Comprueba que no se ha tocado ningún esquema de la base de datos ya publicado.

Los teléfonos tienen datos guardados con esos esquemas. Si uno cambiase, las pruebas de
migración partirían de una base de datos que no existe en ningún teléfono.

  python scripts/comprobar_esquemas.py
"""
import re
import subprocess
import sys
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent
CARPETA = "data/schemas"


def git(raiz, *argumentos):
    return subprocess.run(
        ["git", *argumentos], cwd=raiz, check=True, capture_output=True, text=True, encoding="utf-8"
    ).stdout.strip()


def ultimo_tag(raiz):
    """Último tag vX.Y.Z, sin contar los del propio commit: al publicar hay que comparar con el anterior."""
    tags = {t for t in git(raiz, "tag", "--list").splitlines() if re.fullmatch(r"v\d+\.\d+\.\d+", t)}
    if tags:
        tags -= set(git(raiz, "tag", "--points-at", "HEAD").splitlines())
    return max(tags, key=lambda t: tuple(map(int, t[1:].split("."))), default=None)


def huecos(raiz):
    """Si existe el esquema N, tienen que estar también del 1 al N-1."""
    errores = []
    carpeta = Path(raiz) / CARPETA
    for clase in sorted(p for p in carpeta.glob("*") if p.is_dir()):
        versiones = {int(p.stem) for p in clase.glob("*.json") if p.stem.isdigit()}
        for falta in sorted(set(range(1, max(versiones, default=0))) - versiones):
            errores.append(f"Falta {CARPETA}/{clase.name}/{falta}.json.")
    return errores


def cambiados(raiz, tag):
    """Esquemas que estaban en el tag y ahora son distintos o no están. Los nuevos no cuentan."""
    lineas = git(raiz, "diff", "--no-renames", "--name-status", tag, "--", CARPETA).splitlines()
    errores = []
    for linea in lineas:
        estado, ruta = linea.split("\t", 1)
        if estado != "A" and ruta.endswith(".json"):
            que = "se ha borrado" if estado == "D" else "ha cambiado"
            errores.append(f"{ruta} ya se publicó en {tag} y {que}. Recupéralo y sube la versión de la base de datos.")
    return errores


def comprobar(raiz=RAIZ):
    # Con una copia parcial de git no se verían los tags y todo parecería correcto.
    if git(raiz, "rev-parse", "--is-shallow-repository") == "true":
        return ["La copia de git está incompleta: hace falta fetch-depth: 0."]
    tag = ultimo_tag(raiz)
    print(f"Se compara con {tag}." if tag else "Aún no hay versiones publicadas con las que comparar.")
    return huecos(raiz) + (cambiados(raiz, tag) if tag else [])


def main():
    errores = comprobar()
    for error in errores:
        print(f"::error::{error}")
    if not errores:
        print("Esquemas correctos.")
    return 1 if errores else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
