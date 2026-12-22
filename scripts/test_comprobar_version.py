import http.server
import tempfile
import threading
import unittest
from pathlib import Path

import comprobar_version as cv


class Servidor:
    """Servidor local que responde siempre lo mismo."""

    def __init__(self, estado, cuerpo=b""):
        class Respuesta(http.server.BaseHTTPRequestHandler):
            def do_GET(self):
                self.send_response(estado)
                self.end_headers()
                self.wfile.write(cuerpo)

            def log_message(self, *args):
                pass

        self.http = http.server.HTTPServer(("127.0.0.1", 0), Respuesta)

    def __enter__(self):
        threading.Thread(target=self.http.serve_forever, daemon=True).start()
        return f"http://127.0.0.1:{self.http.server_port}/latest.json"

    def __exit__(self, *args):
        self.http.shutdown()
        self.http.server_close()


class VersionTest(unittest.TestCase):
    def test_codigo(self):
        self.assertEqual(cv.calcular_codigo("0.1.0"), 100)
        self.assertEqual(cv.calcular_codigo("2.34.56"), 23456)

    def test_versiones_no_validas(self):
        for mala in ("", "1.2", "1.2.3.4", "1.100.0", "1.0.100", "1.02.0", "1.2.3-beta", "v1.2.3", "0.0.0", "1.2.3\n"):
            with self.subTest(mala), self.assertRaises(cv.ErrorVersion):
                cv.calcular_codigo(mala)

    def test_tag(self):
        cv.comprobar_tag("v0.1.0", "0.1.0")
        for malo in ("0.1.0", "v0.1.1", "v0.1.0-x", ""):
            with self.subTest(malo), self.assertRaises(cv.ErrorVersion):
                cv.comprobar_tag(malo, "0.1.0")

    def test_tiene_que_ser_mas_nueva(self):
        cv.comprobar_mas_nueva(100, None)
        cv.comprobar_mas_nueva(101, 100)
        for publicado in (100, 101):
            with self.subTest(publicado), self.assertRaises(cv.ErrorVersion):
                cv.comprobar_mas_nueva(100, publicado)

    def test_version_del_proyecto(self):
        cv.calcular_codigo(cv.leer_version())


class PublicadoTest(unittest.TestCase):
    def test_lee_el_numero(self):
        with Servidor(200, b'{"versionCode": 205}') as url:
            self.assertEqual(cv.codigo_publicado(url), 205)

    def test_404_es_la_primera_publicacion(self):
        with Servidor(404) as url:
            self.assertIsNone(cv.codigo_publicado(url))

    def test_cualquier_otro_fallo_para(self):
        casos = [(500, b""), (403, b""), (200, b"<html>"), (200, b"{}"), (200, b"[]"),
                 (200, b'{"versionCode": "9"}'), (200, b'{"versionCode": true}')]
        for estado, cuerpo in casos:
            with self.subTest(estado=estado, cuerpo=cuerpo), Servidor(estado, cuerpo) as url:
                with self.assertRaises(cv.ErrorVersion):
                    cv.codigo_publicado(url)

    def test_sin_conexion_para(self):
        with Servidor(200) as url:
            pass  # Al salir, el servidor ya está apagado.
        with self.assertRaises(cv.ErrorVersion):
            cv.codigo_publicado(url)


class CambiosTest(unittest.TestCase):
    def leer(self, texto):
        with tempfile.TemporaryDirectory() as raiz:
            carpeta = Path(raiz) / "docs" / "cambios"
            carpeta.mkdir(parents=True)
            if texto is not None:
                (carpeta / "0.1.0.md").write_text(texto, encoding="utf-8")
            return cv.leer_cambios("0.1.0", raiz)

    def test_vinetas(self):
        self.assertEqual(self.leer("- Uno\n* Dos\n"), (False, "• Uno\n• Dos"))

    def test_obligatoria(self):
        self.assertEqual(self.leer("obligatoria: si\n\n- Uno"), (True, "• Uno"))
        self.assertEqual(self.leer("Obligatoria: Sí\n- Uno"), (True, "• Uno"))
        self.assertEqual(self.leer("obligatoria: no\n- Uno"), (False, "• Uno"))

    def test_faltan_cambios(self):
        for texto in (None, "", "  \n", "obligatoria: si\n", "- \n-\n", "obligatoria: quizá\n- Uno"):
            with self.subTest(texto), self.assertRaises(cv.ErrorVersion):
                self.leer(texto)


if __name__ == "__main__":
    unittest.main()
