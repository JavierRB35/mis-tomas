"""Genera latest.json, el archivo que consultan los teléfonos para saber si hay versión nueva.

  python scripts/generar_latest.py --apk MisTomas-v0.1.0.apk --salida latest.json
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path

from comprobar_version import RAIZ, ErrorVersion, calcular_codigo, leer_cambios, leer_version

DESCARGAS = "https://github.com/JavierRB35/mis-tomas-updates/releases/download"


def generar(apk, raiz=RAIZ):
    apk = Path(apk)
    version = leer_version(raiz)
    codigo = calcular_codigo(version)
    nombre = f"MisTomas-v{version}.apk"
    # La dirección lleva este nombre: si el archivo se llamase de otra forma, la descarga fallaría.
    if apk.name != nombre:
        raise ErrorVersion(f"La APK se llama {apk.name} y tendría que llamarse {nombre}.")
    if not apk.is_file() or apk.stat().st_size == 0:
        raise ErrorVersion(f"No existe {apk} o está vacía.")
    obligatoria, cambios = leer_cambios(version, raiz)
    contenido = apk.read_bytes()
    return {
        "versionCode": codigo,
        "versionName": version,
        "sha256": hashlib.sha256(contenido).hexdigest(),
        "apkUrl": f"{DESCARGAS}/v{version}/{nombre}",
        "mandatory": obligatoria,
        "changelog_es": cambios,
        "size": len(contenido),
    }


def main(argumentos=None):
    opciones = argparse.ArgumentParser(description="Genera latest.json.")
    opciones.add_argument("--apk", required=True)
    opciones.add_argument("--salida", required=True)
    args = opciones.parse_args(argumentos)
    try:
        datos = generar(args.apk)
    except ErrorVersion as error:
        print(f"::error::{error}")
        return 1
    texto = json.dumps(datos, ensure_ascii=False, indent=2) + "\n"
    Path(args.salida).write_text(texto, encoding="utf-8", newline="\n")
    print(texto)
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
