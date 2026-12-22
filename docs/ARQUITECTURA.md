# Arquitectura

Kotlin, Jetpack Compose y Room. Android 8.0 (API 26) o posterior. Todo se guarda en el teléfono; internet sólo se
usa para buscar versiones nuevas. No hay cuentas, anuncios ni analítica.

## Carpetas

```
MisTomas/
├─ app/        Pantallas, avisos y navegación
│  └─ es/jrb/mistomas/
│     ├─ App.kt              Las piezas, creadas a mano y sólo cuando se usan
│     ├─ MainActivity.kt     Navegación y cierre del modo cuidador
│     ├─ TomaViewModel.kt    Qué toca, contestar y deshacer
│     ├─ avisos/             Avisos (motor), Notificaciones, AvisoActivity (pantalla que salta)
│     └─ pantallas/          Inicio, Toma, Personas, Medicinas, Historial, Ajustes, Imagenes
├─ core-ui/    Colores, letra y componentes grandes
├─ data/       Room, reglas de horarios, copia cifrada, informes, interacciones
│  └─ schemas/               Un JSON por versión de la base; va en el repositorio
├─ updater/    Buscar, descargar, comprobar e instalar versiones
├─ scripts/    Comprobaciones de publicación (Python, con sus pruebas)
├─ docs/       Este documento, publicación, pruebas y novedades por versión
└─ .github/workflows/  ci.yml (cada PR) y release.yml (etiqueta vX.Y.Z)
```

`app` depende de los otros tres, y ellos no dependen entre sí.

## Dependencias principales

AGP 8.13.2 · Kotlin 2.2.21 · Compose BOM 2025.12.00 · Navigation 2.9.6 · Room 2.8.4 · WorkManager 2.11.0 ·
DataStore 1.2.0 · kotlinx.serialization 1.9.0 · Robolectric 4.16.1 en las pruebas. La lista completa está en
`gradle/libs.versions.toml`. No hay biblioteca de inyección ni de red: con este tamaño no compensan.

## Base de datos (versión 1)

```
pacientes ─< medicamentos ─< pautas
                          ─< pausas
                          ─< registro_tomas
```

| Tabla | Qué guarda | Columnas clave |
| --- | --- | --- |
| `pacientes` | Una persona | `nombre`, `color`, `foto`, `zona` (null = la del teléfono), `orden` |
| `medicamentos` | Una medicina de una persona | `patient_id`, `nombre`, `principio_activo`, `forma`, `color`, `unidad`, `comida`, `foto`, `stock`, `aviso_stock_dias`, `archivado` |
| `pautas` | Un horario, vigente en [`desde`, `hasta`) | `horas` (hora y cantidad), `cada_horas`, `dias`, `dias_semana`, `cada_dias`, `ancla` |
| `pausas` | Una interrupción temporal | `desde`, `hasta` (null = hasta que se reanude) |
| `registro_tomas` | Una toma concreta | `prevista`, `cantidad`, `estado` (PENDIENTE, TOMADA, OMITIDA), `real`, `pospuesta_hasta`, `stock_restado`, `cerrada`, y cómo se llamaba la medicina entonces |

Lo que garantiza la propia base, sin depender del código:

- **No se mezclan personas.** Pautas, pausas y tomas apuntan al par (`medicamento_id`, `patient_id`), no sólo a
  la medicina. Una fila con la medicina de una persona y el identificador de otra no entra.
- **Una toma existe una vez.** (`medicamento_id`, `prevista`) es único: pulsar dos veces, posponer o reiniciar no la duplica.

## Decisiones

**Hora de pared.** «A las 09:00» se guarda sin zona. Tras un viaje o el cambio de hora sigue siendo la misma toma,
y no se puede marcar dos veces. Si se prefiere seguir con la hora de casa, `zona` la fija por persona.

**Cambiar un horario no reescribe el pasado.** Se cierra la pauta vigente y se crea otra.

**Cuándo deja de ofrecerse una toma.** A las 6 horas, o a mitad de camino hasta la siguiente de la misma medicina
si eso llega antes. Es para no invitar a tomar dos dosis seguidas. Después queda «sin marcar», que no es «no tomada».

**Un solo motor de avisos.** `Avisos.procesar()` hace siempre lo mismo: suena lo vencido, retira lo contestado y
programa lo siguiente. Se llama desde las alarmas, al encender, al cambiar la hora o los datos y cada 4 horas por
si acaso. Repetirla no tiene efectos.

**`setAlarmClock`.** Es la alarma que Android no retrasa en reposo. Junto a la siguiente se pone otra normal de
respaldo, por si se retira el permiso de alarmas exactas.

**Antes del primer desbloqueo.** Tras un reinicio los datos siguen cifrados. Fuera de ellos sólo se guardan las
próximas horas, sin nombres: el teléfono suena y dice «Es la hora de una medicina».

**La actualización nunca bloquea.** `mandatory` sólo destaca el aviso. Quien depende de los recordatorios no puede
quedarse sin ellos por no haber actualizado.

**Sin borrado al migrar.** No hay migración destructiva: si falta una, la prueba falla antes de publicar.

**Copia de seguridad.** Archivo cifrado con contraseña (PBKDF2 y AES-GCM). La copia automática de Google está
desactivada porque son datos de salud. Al recuperar una copia, lo pendiente se cierra: no se sabe si se tomó.

## Límites conocidos

- Android no deja instalar sin que la persona confirme, salvo en teléfonos administrados por una empresa.
- «Forzar detención» apaga todos los avisos hasta que se abra la app. Ninguna app puede evitarlo.
- Con el teléfono en uso, Android enseña el aviso como una tarjeta arriba, no a pantalla completa. Si justo entonces
  se apaga la pantalla, puede encenderse sin abrir el aviso; la notificación sigue ahí y se repite.
- Si se cambia de zona horaria con el teléfono recién reiniciado y sin desbloquear, suena a la hora anterior.
- Una toma hecha hasta una hora antes de su momento, y después de la última copia, no consta al recuperar esa copia:
  por eso la app pide revisar el historial.
- Xiaomi y Samsung pueden dormir la app si no se les indica lo contrario. «Que no falle ningún aviso» lo explica.
