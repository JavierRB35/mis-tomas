# Mis Tomas · Análisis crítico y plan de mejoras

**Versión 0.1.0 · [Código revisado en 2f0b115](https://github.com/JavierRB35/mis-tomas/tree/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd) · 23 de diciembre de 2026**

## Decisión recomendada

Corregiría tres fallos antes de ampliar el uso de la app. Al abrir el segundo aviso de una misma persona puede aparecer el primero. Tras registrar una omisión, la respuesta destacada puede decir «Sí, tomada». Y al adelantar el reloj en primavera, una combinación de horarios puede quedarse sin aviso. Los tres se reprodujeron con datos ficticios.

La ventaja de Mis Tomas es que una persona mayor puede resolver una tarea cotidiana con muy pocos pasos y sin conexión. Mantendría esa sencillez. La prioridad es que **el aviso que se toca, la toma que se muestra y lo que queda registrado coincidan**.

| Orden | Cambio | Evidencia | Esfuerzo relativo |
| --- | --- | --- | --- |
| [P0-1](#p0-1) | Abrir exactamente la toma del aviso | Pantalla reproducida | Bajo |
| [P0-2](#p0-2) | Resumir correctamente las omisiones y las tomas parciales | Dos pantallas reproducidas | Medio |
| [P0-3](#p0-3) | Unificar la hora efectiva de aviso y caducidad | Motor reproducido | Alto |
| [P1-1](#p1-1) | Conservar la hora desconocida y la ficha histórica | Dos casos reproducidos | Medio |
| [P1-2](#p1-2) | Completar la restauración en una sola operación | Estado intermedio reproducido | Medio |
| [P1-3](#p1-3) | Mostrar la siguiente toma aunque falten semanas | Agenda reproducida | Medio |
| [P1-4](#p1-4) | Comprobar si el aviso se oye en ese teléfono | Revisión de código | Medio |
| [P1-5](#p1-5) | Permitir avisos discretos con el móvil bloqueado | Revisión de código | Medio |
| [P2-1](#p2-1) | Hacer visible lo que se confirma con letra grande | Capturas y pruebas existentes | Medio |

P0 indica un bloqueo de entrega propuesto. P1 reúne mejoras para la siguiente iteración y P2 requiere validar el diseño con usuarios. El esfuerzo estima el alcance del cambio y sus pruebas, sin asumir plazos del equipo.

## Qué conviene conservar

- **Una acción principal y una salida si hay un error.** El botón permanece visible con [letra al 200 %](capturas/letra-doble.png). La espera inicial reduce pulsaciones repetidas y [la confirmación permite deshacer](capturas/hecho.png).
- **Separación entre personas.** Las relaciones de Room comprueban persona y medicamento. El índice único y la transacción de respuesta evitan descontar dos veces por un doble toque. Mantener estas garantías al tocar los avisos.
- **Autonomía sin conexión.** El registro local, la copia cifrada y el aviso genérico antes del primer desbloqueo son decisiones coherentes con el uso familiar. Las mejoras propuestas pueden funcionar sin cuentas ni telemetría.
- **Lenguaje prudente.** El informe distingue «Sin marcar» de «No tomada». Esa misma precisión debería regir el titular de cada pantalla.

## Antes de ampliar el uso

<a id="p0-1"></a>
### P0-1 · Abrir el aviso que se ha pulsado

**Reproducción.** Una persona tiene dos medicinas distintas pendientes, separadas por una hora. En Robolectric se generaron dos notificaciones. Al lanzar el `contentIntent` de la que decía «Segunda», la actividad mostró «Primera». La comprobación se refiere a tocar el cuerpo del aviso. Los botones directos siguen otra ruta.

**Causa.** [Notificaciones.kt](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/avisos/Notificaciones.kt#L60-L82) identifica la notificación por persona y hora, pero pasa a la pantalla solo la persona como dato estructurado. [AvisoActivity.kt](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/avisos/AvisoActivity.kt#L35-L60) escoge el primer bloque de esa persona. [Al recibir otro intent](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/avisos/AvisoActivity.kt#L79-L83) también conserva únicamente la persona. Así se puede confirmar un bloque distinto del que motivó el toque.

**Cambio.** Pasar y leer la pareja `pacienteId + hora prevista` tanto en `onCreate` como en `onNewIntent`. Resolverla contra los bloques vigentes. Si el bloque ya se contestó o caducó, indicarlo antes de ofrecer otro. Después de una respuesta explícita, conservar el recorrido por los bloques restantes.

**Aceptación.** Con A a las 09:00 y B a las 10:00, abrir B muestra B y confirmar solo cambia el registro y las existencias de B. A sigue pendiente. Probar también el orden inverso, la actividad ya abierta, dos personas a la misma hora y un aviso antiguo.

<a id="p0-2"></a>
### P0-2 · Contestar «¿Ya me la tomé?» según el bloque que corresponde

**Reproducción en Compose.** En ambos casos la consulta se hace a las 14:00.

| Registro del día | Titular observado | Ejemplo de respuesta propuesta |
| --- | --- | --- |
| Solo B de las 13:00 marcada como omitida | «Hoy aún no ha tocado ninguna» | «13:00 · B figura como no tomada» |
| A tomada a las 09:00 y B omitida a las 13:00 | «✓ Sí, tomada» con referencia a A | «13:00 · B figura como no tomada». Debajo, el registro anterior de A |

[Inicio.kt](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/pantallas/Inicio.kt#L127-L172) prioriza pendientes y tomas sin marcar, después busca la última tomada. [Agenda.estado](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/main/kotlin/es/jrb/mistomas/data/Agenda.kt#L134-L145) elige esa última solo entre las confirmadas. La lista inferior puede ser correcta aunque la primera frase contradiga la última toma prevista.

**Cambio.** Extraer una función pura de resumen. Conservar visibles las dudas pendientes y distinguirlas de una omisión explícita. Identificar hora y medicina. Si el bloque tiene estados distintos, mostrar el desglose, por ejemplo «09:00 · 1 tomada y 1 no tomada». Reservar el mensaje de día vacío para cuando realmente corresponda.

**Aceptación.** Probar los dos casos de la tabla, un bloque mixto, otro parcialmente pendiente, una toma adelantada, el cambio de día y una jornada sin pauta. El titular, la lista y el historial deben coincidir. Comprobar que TalkBack lee la hora y el estado antes de las acciones.

<a id="p0-3"></a>
### P0-3 · Evitar que el límite de una toma quede antes de su aviso

**Reproducción.** En `Europe/Madrid`, preparar la noche anterior dos horarios para la misma medicina el 28/03/2027, a las 02:30 y a las 04:00. El salto de primavera desplaza las 02:30 a las 03:30. La mitad del intervalo calculado sobre las horas escritas da las 03:15. El aviso queda fuera de su propio plazo y `Agenda.avisos` devuelve **cero avisos para esa toma**. A las 03:05, `agenda.actual` ya la ofrece y `debeSonar` devuelve falso.

[Agenda.kt](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/main/kotlin/es/jrb/mistomas/data/Agenda.kt#L125-L172) compara fechas locales en la pantalla e instantes en los avisos. La [prueba de cambio horario existente](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/test/kotlin/es/jrb/mistomas/data/AgendaTest.kt#L61-L68) cubre el salto ordinario. Añadir una segunda hora cercana revela el desfase. Véase la [resolución de horas inexistentes en Java](https://docs.oracle.com/en/java/javase/17/docs/api/java.base/java/time/LocalDateTime.html#atZone(java.time.ZoneId)).

**Cambio.** Mantener la hora nominal como identificador estable. Resolver en la zona de la persona los instantes efectivos de las dos tomas antes de calcular el límite. Compartir ese cálculo entre inicio, alarmas, posposición y validación de respuestas. Si dos horarios coinciden tras el ajuste o invierten su orden, definir y probar una regla explícita que haga visible el conflicto sin duplicar registros.

**Aceptación.** Para el ejemplo, la toma de las 02:30 tiene su primer aviso a las 03:30 y un límite posterior. A las 03:05 no se muestra como vencida. La de las 04:00 mantiene su identidad. Repetir con el cambio de octubre, zona fija y zona del teléfono. Distinguir las repeticiones configuradas de una segunda toma.

## Siguiente iteración

<a id="p1-1"></a>
### P1-1 · Conservar lo que se sabe del historial

**Dos casos reproducidos.** Al corregir a las 15:15 una toma prevista a las 09:00, «Sí la tomó» exporta 09:00 en «Hora real» sin haber preguntado por la hora. En otro caso, al renombrar una medicina al día siguiente y corregir el estado de ayer, el nombre histórico cambió de «Antes» a «Después».

[Historial.kt](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/pantallas/Historial.kt#L63-L70) solo pide estado. [Repositorio.corregir](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/main/kotlin/es/jrb/mistomas/data/Repositorio.kt#L161-L167) pasa la hora prevista a [guardarRespuesta](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/main/kotlin/es/jrb/mistomas/data/Repositorio.kt#L196-L204), que además copia la ficha actual. [Informe.csv](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/main/kotlin/es/jrb/mistomas/data/Informe.kt#L28-L38) publica el valor como hora real.

**Cambio y aceptación.** Conservar en la corrección el nombre, principio activo y unidad originales. Permitir «Hora desconocida» y, si se quiere, introducir una hora de forma explícita. Si falta, dejar vacía la hora real en CSV y evitar que [Inicio](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/pantallas/Inicio.kt#L161-L170) la sustituya por la prevista. Distinguir la hora de registro de una hora de toma declarada. Verificar los dos casos en historial, resumen y exportación, y que el ajuste de existencias se aplique una sola vez. No reinterpretar automáticamente datos antiguos.

<a id="p1-2"></a>
### P1-2 · Hacer que la restauración sea indivisible para la agenda

**Estado intermedio reproducido.** Copia a las 08:00, toma a las 09:00, restauración a las 10:00. Tras [restaurar](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/main/kotlin/es/jrb/mistomas/data/Copia.kt#L100-L122), un segundo repositorio sobre la misma base vio la toma de las 09:00 como contestable. Tras [cerrarTrasRestaurar](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/main/kotlin/es/jrb/mistomas/data/Repositorio.kt#L222-L229) desapareció. [Ajustes.kt](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/pantallas/Ajustes.kt#L289-L301) ejecuta ambas operaciones por separado. La restauración normal termina correctamente. No se simuló la muerte del proceso ni se observó una alarma real durante esa ventana.

**Cambio y aceptación.** Sustituir los datos y cerrar lo vencido para todas las personas en una única transacción de Room. Reprogramar tras confirmar la operación. Inyectar un fallo antes del cierre del segundo perfil y volver a abrir la base. Solo debe quedar la base anterior íntegra o la restaurada con todas las tomas vencidas cerradas. Las futuras deben seguir programadas. Probar aparte la recuperación de fotos, que se escriben fuera de Room.

<a id="p1-3"></a>
### P1-3 · Distinguir «sin medicinas» de «la próxima es dentro de dos semanas»

**Reproducción.** Una pauta cada 14 días desde el 22/12/2026 a las 09:00 tiene su siguiente toma el 05/01/2027. El 23/12, `hoy` está vacío y `siguiente` es nulo. La rama de [Inicio.kt](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/pantallas/Inicio.kt#L94-L119) dice «No hay medicinas apuntadas». El [editor admite hasta 90 días](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/pantallas/Medicinas.kt#L314-L327) y el [repositorio](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/data/src/main/kotlin/es/jrb/mistomas/data/Repositorio.kt#L344-L347) mira ocho días hacia adelante. Esto demuestra una incoherencia de consulta. No demuestra que se pierda el aviso futuro, pues el motor vuelve a calcularlo periódicamente.

**Cambio y aceptación.** Calcular la próxima fecha por pauta activa, considerando pausas y cambios programados, sin generar 90 días de todas las tomas cada minuto. Reservar «No hay medicinas apuntadas» para un perfil sin medicinas activas. Verificar intervalos de 8, 14 y 90 días, pausa indefinida y reanudación. Ofrecer un calendario para elegir la primera fecha más allá de los siete días visibles.

<a id="p1-4"></a>
### P1-4 · Probar el aviso en el teléfono que se va a usar

[La revisión de permisos](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/pantallas/Ajustes.kt#L157-L202) comprueba varios ajustes útiles. Puede mostrar «Todo está bien puesto» sin comprobar el sonido elegido para el canal ni el efecto de «No molestar». El [protocolo del proyecto](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/docs/PRUEBAS_DISPOSITIVOS.md#L186-L203) ya pide comprobar estas situaciones.

**Cambio y aceptación.** Añadir «Probar aviso en 1 minuto» con datos ficticios, el mismo canal y la misma ruta de alarma, sin acciones que modifiquen tomas. Mostrar qué se comprobó, qué depende del teléfono y cómo repetir la prueba. Probar con canal silencioso, volumen cero, permisos retirados y «No molestar». Confirmar manualmente si se oyó. Una prueba puntual tampoco garantiza la entrega durante toda la noche.

<a id="p1-5"></a>
### P1-5 · Elegir cuánto se muestra con el teléfono bloqueado

[La notificación](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/avisos/Notificaciones.kt#L60-L89) solicita visibilidad pública e incluye persona, medicinas, cantidades y acciones. [La actividad](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/AndroidManifest.xml#L37-L45) puede mostrarse sobre el bloqueo. Lo visible depende también de la configuración del dispositivo. Véase la [guía de Android sobre visibilidad](https://developer.android.com/develop/ui/compose/notifications/create-notification).

**Cambio y aceptación.** Ofrecer una vista previa durante la configuración. En modo discreto, mostrar un aviso genérico y pedir desbloqueo antes de revelar los detalles o registrar acciones. Aplicarlo también a la pantalla completa, confirmaciones, repeticiones y avisos de existencias. Mantener el modo detallado para quien lo elija. Verificar con dos perfiles que al desbloquear se abre el bloque correcto.

## Validación con usuarios

<a id="p2-1"></a>
### P2-1 · Hacer visible lo que se confirma

En la [captura con letra doble](capturas/letra-doble.png) destaca la acción principal y apenas asoma la opción de omitir. [PantallaToma](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/main/kotlin/es/jrb/mistomas/pantallas/Toma.kt#L97-L151) preselecciona todas las medicinas. Con una lista larga puede quedar alguna fuera de vista. Es una hipótesis de usabilidad. Las [pruebas actuales](https://github.com/JavierRB35/mis-tomas/blob/2f0b11515f07ff6ef92ca1d28f22ad6aef9194bd/app/src/test/kotlin/es/jrb/mistomas/PantallasTest.kt#L48-L61) verifican tamaño y selección parcial, pero no si la persona comprende qué va a registrar.

Probar primero un contador visible «3 seleccionadas de 4» y una indicación «Hay más abajo» cuando proceda. Mantener un solo toque en el caso sencillo. Comparar ambos diseños con personas mayores y cuidadores, usando nombres ficticios, letra al 100 % y al 200 %, y TalkBack. Pedir que registren solo dos de tres medicinas, deshagan un error y averigüen cuál quedó pendiente. Medir registros incorrectos, tareas completadas sin ayuda y tiempo hasta corregir. Si se confirma por error una medicina que quedó fuera de vista, revisar el diseño antes de extenderlo.

## Evidencia y límites

- Se revisaron código, capturas, documentación y pruebas de la versión indicada. Se compiló la APK de depuración y `lintDebug` terminó sin incidencias. Pasaron **91 pruebas de los módulos Android** sin reutilizar resultados de pruebas y **26 pruebas de scripts Python**. Versión y esquemas pasaron sus comprobaciones. El repositorio aún no ofrecía una versión anterior para comparar los esquemas.
- Se ejecutaron además **ocho comprobaciones locales de caracterización** con datos ficticios. Cubrieron P0-1, los dos casos de P0-2, P0-3, los dos casos de P1-1, P1-2 y P1-3. Verifican el comportamiento actual, incluido el indeseado. Al corregirlo hay que escribir aserciones del resultado esperado. Esta propuesta solo añade documentación.
- No se ejecutaron pruebas en teléfonos físicos ni sesiones con usuarios. El [plan de 32 casos](PRUEBAS_DISPOSITIVOS.md) está sin resultados en la revisión consultada. Antes de entregar, registrar modelo, versión, configuración y retrasos conforme a ese plan. Añadir los escenarios P0 a los casos de avisos simultáneos y cambio horario.
- El análisis evalúa el funcionamiento de la aplicación. La idoneidad clínica de las pautas, los márgenes y las reglas de interacciones queda fuera de su alcance.

## Prompt para el desarrollador

> Trabaja en `JavierRB35/mis-tomas`. Lee `CONTRIBUTING.md` y este análisis. Revisa las diferencias desde `2f0b115` y empieza por P0-1. Reproduce el fallo con una prueba de Robolectric que abra el segundo aviso de una misma persona y exija que se muestre el segundo bloque. Comprueba que falla antes de corregir. Resuelve la selección en apertura y reutilización de la actividad. Demuestra que confirmar solo afecta al bloque elegido y deja el otro pendiente.
>
> Continúa con P0-2 y P0-3 en PR independientes hacia `develop`. Aplica en cada una los criterios de aceptación y añade pruebas de regresión. Mantén el funcionamiento sin conexión, la separación de perfiles, el historial y la posibilidad de deshacer. Si necesitas modificar Room, sigue las reglas de migración del proyecto. Evita cambios de pauta o decisiones clínicas. Si surge un conflicto de horarios sin regla definida, documéntalo y solicita una decisión de producto.
>
> Ejecuta las comprobaciones de `CONTRIBUTING.md`. Incluye en cada PR el caso antes y después, archivos modificados, pruebas ejecutadas y pendientes de dispositivo. Usa solo datos ficticios. Deja P1 y P2 como trabajo posterior. No fusiones ni publiques una versión.
