# Cómo se trabaja en Mis Tomas

## Ramas y cambios

- `main`: solo lo que se publica. `develop`: donde se junta el trabajo.
- Cada cambio va en su rama, sale de `develop` y vuelve a `develop` con una petición de cambios (PR).
- No se mezcla nada con la CI en rojo. Para comprobarlo antes en tu equipo:

```powershell
.\gradlew.bat testDebugUnitTest lintDebug assembleDebug
python -m unittest discover -s scripts -p "test_*.py"
python scripts/comprobar_version.py
python scripts/comprobar_esquemas.py
```

- De `develop` a `main` se pasa con otra PR, uniendo con «Create a merge commit» (no «Squash»), para que las dos ramas no se separen.

## Versión

- Está en un único sitio: `appVersionName` en `gradle.properties`, con la forma `X.Y.Z` (Y y Z menores que 100).
- Cada versión necesita su `docs/cambios/X.Y.Z.md`, escrito para quien usa la app. Si la primera línea es `obligatoria: si`, la app insiste más en actualizar, pero nunca deja de avisar de las tomas.
- Un número publicado no se reutiliza. Los pasos para publicar están en [docs/PUBLICAR.md](docs/PUBLICAR.md).

## Base de datos

Dentro hay historiales de medicación de personas reales. **Una actualización nunca borra datos.**

- Prohibido `fallbackToDestructiveMigration` y sus variantes.
- Cualquier cambio en las tablas exige, en la misma PR:
  1. Subir en uno la versión de la base de datos de Room.
  2. Escribir la `Migration` de la versión anterior a la nueva.
  3. Añadir su prueba en `MigracionesTest` (`:data`), con datos dentro y comprobando que siguen ahí.
  4. Incluir el archivo nuevo `data/schemas/<clase>/<N>.json`, que se genera al compilar.
- Los archivos `N.json` ya publicados no se cambian ni se borran. La CI lo comprueba.

## Claves

Nunca se suben al repositorio claves de firma, contraseñas ni tokens. Tampoco capturas ni copias de seguridad con datos de pacientes reales.
