"""Comprueba lo que se va a publicar: firma, certificado, nombre de paquete y versión.

  python scripts/comprobar_paquete.py --apk app.apk [--aab app.aab] --certificado SHA256 --build-tools RUTA
"""
import argparse
import re
import shutil
import subprocess
import sys
from pathlib import Path

from comprobar_version import ErrorVersion, calcular_codigo, leer_version

PAQUETE = "es.jrb.mistomas"


def normalizar(huella):
    """Admite la huella con o sin dos puntos, como la enseñan keytool y apksigner."""
    limpia = re.sub(r"[\s:]", "", huella).lower()
    if not re.fullmatch(r"[0-9a-f]{64}", limpia):
        raise ErrorVersion("SIGNING_CERT_SHA256 está vacía o mal copiada: son 64 letras y números (docs/PUBLICAR.md).")
    return limpia


def comprobar_certificados(huellas, esperada, que):
    """Tiene que haber un único firmante, y ser el nuestro."""
    encontradas = {normalizar(h) for h in huellas}
    if not encontradas:
        raise ErrorVersion(f"{que} no está firmada.")
    if encontradas != {esperada}:
        raise ErrorVersion(f"{que} está firmada con otra clave ({', '.join(sorted(encontradas))}). No se publica.")


def comprobar_ficha(ficha, version, codigo):
    """Revisa la salida de «aapt2 dump badging»."""
    paquete = re.search(r"^package: name='([^']*)' versionCode='([^']*)' versionName='([^']*)'", ficha, re.MULTILINE)
    esperado = (PAQUETE, str(codigo), version)
    if not paquete or paquete.groups() != esperado:
        raise ErrorVersion(f"La APK dice {paquete.groups() if paquete else 'nada'} y se esperaba {esperado}.")
    if "application-debuggable" in ficha:
        raise ErrorVersion("La APK es de pruebas (debuggable). No se publica.")


def ejecutar(*orden):
    # shutil.which encuentra también apksigner.bat, para poder usarlo en Windows.
    programa = shutil.which(str(orden[0]))
    if not programa:
        raise ErrorVersion(f"No se encuentra {orden[0]}.")
    resultado = subprocess.run(
        [programa, *map(str, orden[1:])], capture_output=True, text=True, encoding="utf-8", errors="replace"
    )
    if resultado.returncode != 0:
        raise ErrorVersion(f"{Path(programa).stem} ha fallado: {(resultado.stdout + resultado.stderr).strip()}")
    return resultado.stdout


def main(argumentos=None):
    opciones = argparse.ArgumentParser(description="Comprueba la APK y el AAB firmados.")
    opciones.add_argument("--apk", required=True)
    opciones.add_argument("--aab")
    opciones.add_argument("--certificado", required=True)
    opciones.add_argument("--build-tools", required=True, type=Path)
    args = opciones.parse_args(argumentos)
    try:
        esperada = normalizar(args.certificado)
        version = leer_version()
        firma = ejecutar(args.build_tools / "apksigner", "verify", "--print-certs", args.apk)
        comprobar_certificados(re.findall(r"certificate SHA-256 digest: (\S+)", firma), esperada, "La APK")
        ficha = ejecutar(args.build_tools / "aapt2", "dump", "badging", args.apk)
        comprobar_ficha(ficha, version, calcular_codigo(version))
        if args.aab:
            # jarsigner sale sin error aunque no haya firma: hay que leer lo que dice.
            if "jar verified" not in ejecutar("jarsigner", "-J-Duser.language=en", "-verify", args.aab):
                raise ErrorVersion("El AAB no está firmado.")
            firma = ejecutar("keytool", "-J-Duser.language=en", "-printcert", "-jarfile", args.aab)
            comprobar_certificados(re.findall(r"SHA256: (\S+)", firma), esperada, "El AAB")
    except ErrorVersion as error:
        print(f"::error::{error}")
        return 1
    print(f"Firma, paquete y versión {version} correctos.")
    return 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
