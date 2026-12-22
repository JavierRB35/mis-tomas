"""Comprueba la versión de la app antes de publicarla.

  python scripts/comprobar_version.py                      formato y cambios escritos
  python scripts/comprobar_version.py --tag v0.1.0         además, que el tag coincida
  python scripts/comprobar_version.py --publicado URL      además, que sea más nueva que la publicada
"""
import argparse
import json
import os
import re
import sys
import urllib.error
import urllib.request
from pathlib import Path

RAIZ = Path(__file__).resolve().parent.parent


class ErrorVersion(Exception):
    """Motivo, en español llano, por el que no se puede seguir."""


def leer_version(raiz=RAIZ):
    texto = (Path(raiz) / "gradle.properties").read_text(encoding="utf-8")
    encontrada = re.search(r"^appVersionName=(.*)$", texto, re.MULTILINE)
    if not encontrada:
        raise ErrorVersion("Falta appVersionName en gradle.properties.")
    return encontrada.group(1).strip()


def calcular_codigo(version):
    """La misma cuenta que hace app/build.gradle.kts."""
    if not re.fullmatch(r"(0|[1-9][0-9]*)\.(0|[1-9][0-9]?)\.(0|[1-9][0-9]?)", version):
        raise ErrorVersion(f"La versión «{version}» no es válida: tiene que ser X.Y.Z, con Y y Z menores que 100.")
    x, y, z = map(int, version.split("."))
    codigo = x * 10000 + y * 100 + z
    if codigo == 0:
        raise ErrorVersion("La versión 0.0.0 no se puede publicar.")
    return codigo


def leer_cambios(version, raiz=RAIZ):
    """Devuelve (obligatoria, texto) de docs/cambios/X.Y.Z.md."""
    ruta = Path(raiz) / "docs" / "cambios" / f"{version}.md"
    if not ruta.is_file():
        raise ErrorVersion(f"Falta docs/cambios/{version}.md: escribe ahí qué hay de nuevo.")
    lineas = ruta.read_text(encoding="utf-8-sig").strip().splitlines()
    obligatoria = False
    if lineas and lineas[0].lower().startswith("obligatoria:"):
        valor = lineas.pop(0).split(":", 1)[1].strip().lower()
        if valor not in ("si", "sí", "no"):
            raise ErrorVersion(f"En docs/cambios/{version}.md, «obligatoria» solo puede ser «si» o «no».")
        obligatoria = valor != "no"
    # El teléfono enseña el texto tal cual, así que el guion de Markdown pasa a ser una viñeta.
    texto = "\n".join(re.sub(r"^\s*[-*]\s+", "• ", linea.rstrip()) for linea in lineas).strip()
    if not re.search(r"\w", texto):
        raise ErrorVersion(f"docs/cambios/{version}.md está vacío: escribe qué hay de nuevo.")
    return obligatoria, texto


def comprobar_tag(tag, version):
    if tag != f"v{version}":
        raise ErrorVersion(f"El tag es «{tag}», pero gradle.properties dice {version}: tendría que ser «v{version}».")


def codigo_publicado(url):
    """versionCode que ven ahora los teléfonos, o None si aún no hay nada publicado.

    Solo un 404 significa «nada publicado». Ante cualquier otro fallo se para:
    seguir a ciegas podría publicar una versión más vieja que la actual.
    """
    peticion = urllib.request.Request(url, headers={"Cache-Control": "no-cache"})
    try:
        with urllib.request.urlopen(peticion, timeout=30) as respuesta:
            codigo = json.load(respuesta)["versionCode"]
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return None
        raise ErrorVersion(f"No se pudo consultar la versión publicada (respuesta {error.code}).") from error
    except OSError as error:
        raise ErrorVersion(f"No se pudo consultar la versión publicada: {error}") from error
    except (ValueError, KeyError, TypeError) as error:
        raise ErrorVersion("El latest.json publicado no se entiende.") from error
    if type(codigo) is not int:
        raise ErrorVersion("El versionCode publicado no es un número.")
    return codigo


def comprobar_mas_nueva(codigo, publicado):
    if publicado is not None and codigo <= publicado:
        raise ErrorVersion(
            f"El versionCode {codigo} no es mayor que el publicado ({publicado}). "
            "Sube appVersionName: una versión publicada nunca se sustituye."
        )


def main(argumentos=None):
    opciones = argparse.ArgumentParser(description="Comprueba la versión de la app.")
    opciones.add_argument("--tag")
    opciones.add_argument("--publicado", metavar="URL")
    args = opciones.parse_args(argumentos)
    try:
        version = leer_version()
        codigo = calcular_codigo(version)
        if args.tag is not None:
            comprobar_tag(args.tag, version)
        leer_cambios(version)
        primera = False
        if args.publicado:
            publicado = codigo_publicado(args.publicado)
            comprobar_mas_nueva(codigo, publicado)
            primera = publicado is None
            print("Aún no hay nada publicado." if primera else f"Publicado ahora: {publicado}.")
    except ErrorVersion as error:
        print(f"::error::{error}")
        return 1
    print(f"Versión {version} ({codigo}) correcta.")
    if salida := os.environ.get("GITHUB_OUTPUT"):
        with open(salida, "a", encoding="utf-8") as archivo:
            archivo.write(f"version={version}\nversion_code={codigo}\nprimera={str(primera).lower()}\n")
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
