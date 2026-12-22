import tempfile
import unittest
from pathlib import Path

import comprobar_esquemas as ce


class EsquemasTest(unittest.TestCase):
    """Usa un repositorio git de verdad, creado en una carpeta temporal."""

    def setUp(self):
        temporal = tempfile.TemporaryDirectory(ignore_cleanup_errors=True)
        self.addCleanup(temporal.cleanup)
        self.raiz = Path(temporal.name) / "repo"
        self.raiz.mkdir()
        self.git("init", "-q")
        self.esquemas = self.raiz / "data" / "schemas" / "BaseDatos"
        self.esquemas.mkdir(parents=True)
        self.escribir(1, "uno")
        self.guardar("v0.1.0")

    def git(self, *argumentos):
        return ce.git(self.raiz, "-c", "user.name=p", "-c", "user.email=p@example.invalid",
                      "-c", "commit.gpgsign=false", "-c", "tag.gpgsign=false", *argumentos)

    def escribir(self, version, texto):
        (self.esquemas / f"{version}.json").write_text(texto, encoding="utf-8")

    def guardar(self, tag=None):
        self.git("add", "-A")
        self.git("commit", "-q", "--allow-empty", "-m", "x")
        if tag:
            self.git("tag", tag)

    def test_esquema_nuevo_permitido(self):
        self.guardar()
        self.escribir(2, "dos")
        self.assertEqual(ce.comprobar(self.raiz), [])
        self.guardar()
        self.assertEqual(ce.comprobar(self.raiz), [])

    def test_modificar_uno_publicado(self):
        self.guardar()
        self.escribir(1, "otro")
        self.assertIn("ha cambiado", ce.comprobar(self.raiz)[0])

    def test_borrar_uno_publicado(self):
        (self.esquemas / "1.json").unlink()
        self.guardar()
        self.assertIn("se ha borrado", ce.comprobar(self.raiz)[0])

    def test_al_publicar_se_compara_con_el_tag_anterior(self):
        self.escribir(1, "otro")
        self.guardar("v0.2.0")
        self.assertIn("v0.1.0", ce.comprobar(self.raiz)[0])

    def test_orden_numerico_y_tags_ajenos(self):
        for tag in ("v0.9.0", "v0.10.0", "prueba", "v9.9"):
            self.guardar(tag)
        self.guardar()
        self.assertEqual(ce.ultimo_tag(self.raiz), "v0.10.0")

    def test_huecos(self):
        self.escribir(4, "cuatro")
        errores = ce.comprobar(self.raiz)
        self.assertEqual([e.split("/")[-1] for e in errores], ["2.json.", "3.json."])

    def test_sin_tags_ni_esquemas(self):
        self.git("tag", "-d", "v0.1.0")
        (self.esquemas / "1.json").unlink()
        self.assertEqual(ce.comprobar(self.raiz), [])

    def test_copia_parcial(self):
        self.guardar()
        copia = self.raiz.parent / "copia"
        self.git("clone", "-q", "--depth", "1", self.raiz.as_uri(), str(copia))
        self.assertIn("incompleta", ce.comprobar(copia)[0])


if __name__ == "__main__":
    unittest.main()
