# Mis Tomas

Aplicación Android para que una persona mayor sepa qué medicina toca, la marque como tomada y pueda mirar si ya
la tomó. Lleva a varias personas en el mismo teléfono y funciona sin internet.

| Llega la hora | Tomada | ¿Ya me la tomé? | Modo cuidador | Letra al doble |
| --- | --- | --- | --- | --- |
| ![](docs/capturas/aviso.png) | ![](docs/capturas/hecho.png) | ![](docs/capturas/ya-me-la-tome.png) | ![](docs/capturas/cuidador.png) | ![](docs/capturas/letra-doble.png) |

- **La persona** ve una sola cosa cada vez: lo que toca ahora, un botón grande y «Me he equivocado: deshacer».
- **Quien cuida** entra manteniendo pulsado «Configurar» (con clave de 4 cifras si se quiere): medicinas,
  horarios, pausas, historial, informe para el médico, viajes y copia de seguridad.

> Mis Tomas recuerda y apunta; no es un producto sanitario. El aviso de interacciones usa una lista corta y
> orientativa: que no avise **no** significa que la combinación sea segura.

## Documentos

- [Arquitectura, base de datos y decisiones](docs/ARQUITECTURA.md)
- [Cómo se trabaja: ramas, versiones y migraciones](CONTRIBUTING.md)
- [Publicar una versión](docs/PUBLICAR.md)
- [Actualizador](updater/README.md)
- [Pruebas en teléfonos de verdad](docs/PRUEBAS_DISPOSITIVOS.md)

## Compilar

Hace falta JDK 17 y el SDK de Android 36.

```
./gradlew testDebugUnitTest lintDebug :app:assembleDebug
```
