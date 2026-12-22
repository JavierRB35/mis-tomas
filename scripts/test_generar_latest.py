import hashlib
import tempfile
import unittest
from pathlib import Path

from comprobar_version import ErrorVersion
from generar_latest import generar


class GenerarLatestTest(unittest.TestCase):
    def setUp(self):
        temporal = tempfile.TemporaryDirectory()
        self.addCleanup(temporal.cleanup)
        self.raiz = Path(temporal.name)
        (self.raiz / "docs" / "cambios").mkdir(parents=True)
        (self.raiz / "gradle.properties").write_text("a=b\nappVersionName=1.2.3\n", encoding="utf-8")
        self.cambios = self.raiz / "docs" / "cambios" / "1.2.3.md"
        self.cambios.write_text("obligatoria: si\n- Más rápido\n", encoding="utf-8")
        self.apk = self.raiz / "MisTomas-v1.2.3.apk"
        self.apk.write_bytes(b"contenido")

    def test_contenido(self):
        self.assertEqual(generar(self.apk, self.raiz), {
            "versionCode": 10203,
            "versionName": "1.2.3",
            "sha256": hashlib.sha256(b"contenido").hexdigest(),
            "apkUrl": "https://github.com/JavierRB35/mis-tomas-updates/releases/download/v1.2.3/MisTomas-v1.2.3.apk",
            "mandatory": True,
            "changelog_es": "• Más rápido",
            "size": 9,
        })

    def test_sin_cambios_escritos(self):
        self.cambios.unlink()
        with self.assertRaises(ErrorVersion):
            generar(self.apk, self.raiz)

    def test_apk_vacia_o_con_otro_nombre(self):
        otra = self.raiz / "app-release.apk"
        otra.write_bytes(b"x")
        with self.assertRaises(ErrorVersion):
            generar(otra, self.raiz)
        self.apk.write_bytes(b"")
        with self.assertRaises(ErrorVersion):
            generar(self.apk, self.raiz)


if __name__ == "__main__":
    unittest.main()
