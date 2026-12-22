import unittest

import comprobar_paquete as cp
from comprobar_version import ErrorVersion

HUELLA = "ab" * 32
FICHA = "package: name='es.jrb.mistomas' versionCode='100' versionName='0.1.0' platformBuildVersionName='16'\n"


class PaqueteTest(unittest.TestCase):
    def test_huella_con_y_sin_dos_puntos(self):
        self.assertEqual(cp.normalizar(HUELLA), HUELLA)
        self.assertEqual(cp.normalizar(" " + ":".join(["AB"] * 32) + "\n"), HUELLA)
        for mala in ("", "ab", "zz" * 32):
            with self.subTest(mala), self.assertRaises(ErrorVersion):
                cp.normalizar(mala)

    def test_certificados(self):
        cp.comprobar_certificados([HUELLA, HUELLA], HUELLA, "La APK")
        for malas in ([], ["cd" * 32], [HUELLA, "cd" * 32]):
            with self.subTest(malas), self.assertRaises(ErrorVersion):
                cp.comprobar_certificados(malas, HUELLA, "La APK")

    def test_ficha(self):
        cp.comprobar_ficha(FICHA, "0.1.0", 100)
        malas = (
            "", FICHA + "application-debuggable\n", FICHA.replace("mistomas'", "mistomas.debug'"),
            FICHA.replace("'100'", "'99'"), FICHA.replace("'0.1.0'", "'0.1.1'"),
        )
        for mala in malas:
            with self.subTest(mala), self.assertRaises(ErrorVersion):
                cp.comprobar_ficha(mala, "0.1.0", 100)


if __name__ == "__main__":
    unittest.main()
