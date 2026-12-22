# updater: versiones nuevas de Mis Tomas

Busca una versión nueva, la descarga, la comprueba y abre el instalador de Android.

## Cómo funciona

1. `check()` lee el archivo de versión. Sólo cuenta como nueva si su `versionCode` es mayor que el instalado.
2. `download(info)` descarga la APK en la caché de la app (carpeta `updates/`) con extensión `.part`.
   Sólo cambia de nombre si coinciden tamaño (si se publica), SHA-256, nombre de paquete, `versionCode` y
   certificado de firma. Si algo no cuadra, se borra.
3. `install(activity, info)` repite todas las comprobaciones y abre el instalador. Antes hay que mirar
   `canInstall()`; si es `false`, se abre `permissionIntent()`.

Sólo se admite https, también en cada redirección (cinco como máximo). La excepción son las pruebas: http hacia
`localhost`, `127.0.0.1` o `10.0.2.2` en una compilación *debuggable*, que además debe permitir tráfico sin
cifrar en su propio manifiesto de depuración.

Una vez al día, con red y batería suficiente, `UpdateWorker` repite el paso 1. Descarga sólo si la red no es de
pago y deja un aviso discreto. Sus fallos no se enseñan. El aviso vuelve al día siguiente mientras siga pendiente.

`mandatory` sólo cambia el énfasis del aviso. Nunca debe impedir usar la app: hay recordatorios de medicación.

## Archivo de versión

```json
{
  "versionCode": 200,
  "versionName": "0.2.0",
  "sha256": "64 cifras hexadecimales",
  "apkUrl": "https://…/MisTomas-v0.2.0.apk",
  "size": 12345678,
  "mandatory": false,
  "changelog_es": "Letras más grandes."
}
```

`size`, `mandatory` y `changelog_es` son opcionales. Tamaño máximo: 200 MB.

## Uso desde la app

La `Application` implementa `UpdaterProvider` con un único `UpdaterManager` y llama a
`UpdateScheduler.schedule(this)`. El aviso abre la app con el extra `"abrir" = "actualizacion"`.
El permiso `POST_NOTIFICATIONS` lo declara y lo pide la app.

## Limitación: la persona siempre confirma

Con este método Android no deja instalar en silencio: la persona autoriza una vez a Mis Tomas a instalar
aplicaciones y confirma cada actualización. Las excepciones son:

- **Dispositivo administrado**: el *device owner*, o el *profile owner* afiliado, instala sin confirmación.
  No es el caso de un teléfono particular normal.
- **Android 12 o posterior**, como posible mejora: usar `PackageInstaller` con
  `setRequireUserAction(USER_ACTION_NOT_REQUIRED)`. Hacen falta todas estas condiciones:
  - tener concedido `REQUEST_INSTALL_PACKAGES` y declarar `UPDATE_PACKAGES_WITHOUT_USER_ACTION`;
  - que la app se actualice a sí misma, o que quien instala sea el instalador registrado de la versión ya
    instalada (o su *update owner*, si esa protección está activa);
  - que la versión nueva apunte a una API reciente: 29 en Android 12, 30 en Android 13, 31 en Android 14,
    33 en Android 15 y 34 en Android 16. El mínimo sube con cada versión.

  Aun así, Android puede pedir confirmación (`STATUS_PENDING_USER_ACTION`) y habría que conservar el camino actual.

Fuentes: [PackageInstaller](https://developer.android.com/reference/android/content/pm/PackageInstaller) y
[setRequireUserAction](https://developer.android.com/reference/android/content/pm/PackageInstaller.SessionParams#setRequireUserAction(int)),
consultadas el 22 de diciembre de 2026.

## Pruebas

`sh ./gradlew :updater:testDebugUnitTest :updater:lintDebug`

Falta por ver en un teléfono de verdad: la lectura de la firma de una APK real y el paso por el instalador.
