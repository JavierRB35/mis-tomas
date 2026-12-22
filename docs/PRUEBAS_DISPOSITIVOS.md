# Pruebas en teléfonos de verdad

Lo más importante de Mis Tomas es que el aviso suene. Cada marca cierra las apps a su manera para ahorrar batería, así que hay que probarlo en teléfonos reales, **con el ahorro de batería activado**, tal como lo tendrá la persona que lo use.

Usa pacientes y medicinas inventados. No hagas las pruebas en un teléfono del que alguien dependa para sus tomas.

## Resumen por teléfono

Copia esta tabla para cada versión que pruebes.

| | Samsung | Xiaomi | Pixel |
| --- | --- | --- | --- |
| Modelo | | | |
| Android / One UI / HyperOS o MIUI | | | |
| Versión de Mis Tomas | | | |
| Fecha y quién prueba | | | |
| Casos superados | | | |
| Casos con fallo (número) | | | |
| ¿Se puede entregar? | | | |

**No se entrega** si falla alguno de los casos 1 a 20, 23 a 30 o 32.

## Preparar cada teléfono

Haz dos rondas: la **A**, con el teléfono como sale de fábrica y solo los permisos que pide la app; y la **B**, con los ajustes de esta lista. Si algo falla en A y funciona en B, ese ajuste es imprescindible: apúntalo y déjalo hecho al entregar el teléfono. Los nombres de los menús cambian un poco según la versión.

**Samsung (One UI)**

- [ ] Ajustes → Batería → Límites de uso en segundo plano: «Poner aplicaciones sin usar en suspensión» **activado** (es lo que se quiere poner a prueba).
- [ ] Ronda A: Mis Tomas no está en ninguna lista. Mira varios días después si Samsung la ha metido en «Aplicaciones en suspensión» o «en suspensión profunda».
- [ ] Ronda B: añadirla a «Aplicaciones que nunca se suspenden», y Ajustes → Aplicaciones → Mis Tomas → Batería → «Sin restricciones».
- [ ] Prueba extra: ponerla a mano en «Suspensión profunda». Es normal que deje de avisar; la app debería advertirlo al abrirla.
- [ ] Reinicio automático (Mantenimiento del dispositivo → Optimización automática, o Actualización de software): activarlo y repetir el caso 5 a la mañana siguiente.

**Xiaomi, Redmi y POCO (HyperOS o MIUI)**

- [ ] Ronda A: ahorro de batería de la app en el valor de fábrica e inicio automático desactivado.
- [ ] Ronda B: Ajustes → Aplicaciones → Mis Tomas → **Inicio automático** activado.
- [ ] Ronda B: en la misma pantalla, Ahorro de batería → **Sin restricciones**.
- [ ] Ronda B: Otros permisos → **Mostrar en pantalla de bloqueo** y **Mostrar ventanas emergentes mientras se ejecuta en segundo plano**, permitidos.
- [ ] Ronda B: en Recientes, mantener pulsada la app y tocar el candado.

**Pixel**

- [ ] Ajustes → Batería → **Batería adaptativa** activada (en algunas versiones está dentro de Ahorro de batería).
- [ ] Ronda A: Ajustes → Aplicaciones → Mis Tomas → Uso de batería → «Optimizado».
- [ ] Ronda B: lo mismo, en «Sin restricciones».

## Comandos para el ordenador

Hacen falta la depuración USB y `adb`. Si hay varios aparatos conectados, escribe `adb -s NUMERO` en lugar de `adb` (el número sale con `adb devices`).

El teléfono enchufado no ahorra batería. Por eso los casos de noche se hacen **sin cable**, y los comandos primero le hacen creer que está desenchufado.

```powershell
adb devices
$app = "es.jrb.mistomas"

# Avisos que la app tiene pedidos a Android
adb shell dumpsys alarm | Select-String $app

# Simular el reposo profundo de la noche
adb shell dumpsys battery unplug
adb shell input keyevent KEYCODE_SLEEP
adb shell dumpsys deviceidle force-idle
adb shell dumpsys deviceidle get deep      # tiene que decir IDLE

# Salir del reposo. No lo olvides: si no, el teléfono se queda así
adb shell dumpsys deviceidle unforce
adb shell dumpsys battery reset

# Grupo de ahorro que Android da a la app (10 activa, 20 habitual, 30 frecuente, 40 rara, 45 restringida)
adb shell am get-standby-bucket $app
adb shell am set-standby-bucket $app rare

# Guardar lo ocurrido después de un fallo (contiene datos del teléfono: no lo publiques)
adb logcat -d > "$HOME\Desktop\mistomas-registro.txt"
```

## Casos

«Margen» es el retraso máximo admitido. Al lado de cada marca, apunta el retraso medido o el fallo. Si no se dice otra cosa, los ajustes de la app son los de fábrica: posponer 10 minutos; repetir cada 10 minutos, 3 veces.

### Que suene

#### 1. Pantalla apagada una hora

- **Pasos:** Crea una toma para dentro de 1 hora. Bloquea el teléfono, sin cable, y no lo toques.
- **Tiene que pasar:** Suena, vibra y se ve el aviso con la pantalla bloqueada, con el nombre del paciente.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 2. Toda la noche

- **Pasos:** Teléfono sin cable y quieto sobre una mesa desde la noche. Toma a la mañana siguiente, con al menos 8 horas de reposo. Repite 3 noches.
- **Tiene que pasar:** Suena las tres mañanas sin haber tocado el teléfono.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 3. Reposo profundo simulado

- **Pasos:** Crea una toma para dentro de 5 minutos. Ejecuta los comandos de «Simular el reposo profundo» y espera. Al acabar, ejecuta los de salir.
- **Tiene que pasar:** Suena aunque `get deep` diga `IDLE`.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 4. App quitada de Recientes

- **Pasos:** Crea una toma para dentro de 10 minutos. Abre Recientes, desliza Mis Tomas para cerrarla y bloquea. Repite con «Cerrar todo».
- **Tiene que pasar:** Suena igual.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 5. Reinicio sin desbloquear

- **Pasos:** Con PIN de pantalla puesto, crea una toma para dentro de 10 minutos. Reinicia y **no** escribas el PIN.
- **Tiene que pasar:** Avisa a su hora. Puede ser un aviso sin nombres, porque los datos siguen cerrados hasta escribir el PIN. Si no avisa, apúntalo como fallo: ocurre de verdad cuando el teléfono se reinicia solo de noche.
- **Margen:** 2 minutos.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 6. Reinicio y desbloqueo

- **Pasos:** Crea una toma para dentro de 10 minutos. Reinicia, escribe el PIN y no abras la app.
- **Tiene que pasar:** Avisa a su hora. Repite con una toma que venza mientras está apagado: tiene que avisar poco después de desbloquear.
- **Margen:** 2 minutos.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 7. Dos pacientes a la misma hora

- **Pasos:** Dos pacientes con una toma a la misma hora.
- **Tiene que pasar:** Se ve claramente que son dos personas. Contestar por una no marca ni quita el aviso de la otra.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 8. Tres medicinas a la misma hora

- **Pasos:** Un paciente con 3 medicinas a la misma hora.
- **Tiene que pasar:** Un solo aviso con las tres. Se pueden marcar todas de una vez o solo alguna, y la que quede sin marcar sigue pendiente.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 9. Posponer

- **Pasos:** Pospón un aviso y bloquea el teléfono. Pospón otra vez el siguiente.
- **Tiene que pasar:** Vuelve a sonar a los 10 minutos cada vez y la toma sigue pendiente.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 10. No contestar

- **Pasos:** Deja sonar un aviso sin tocar nada durante 45 minutos.
- **Tiene que pasar:** Se repite cada 10 minutos, 3 veces, y luego para. La toma queda sin marcar, nunca como tomada.
- **Margen:** 1 minuto por repetición.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 11. Teléfono en silencio

- **Pasos:** Silencio total, y luego solo vibración.
- **Tiene que pasar:** Se comporta como explica la app. El aviso siempre queda a la vista y, si no va a sonar, la app lo advierte antes.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 12. No molestar

- **Pasos:** Activa No molestar y espera una toma. Repite permitiendo alarmas y sin permitirlas.
- **Tiene que pasar:** Con alarmas permitidas, suena. Sin permitirlas, el aviso queda a la vista al encender la pantalla y la app advierte de que puede no sonar.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

### Relojes y viajes

#### 13. Cambio de hora a mano

- **Pasos:** Con una toma pendiente para más tarde, desactiva la hora automática en Ajustes y adelanta el reloj hasta 2 minutos antes de la toma. Al terminar, activa la hora automática.
- **Tiene que pasar:** Suena a la hora que marca el reloj. No se duplica ni se pierde ninguna toma.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 14. Cambio de zona horaria

- **Pasos:** Con una toma pendiente, pasa el teléfono a la hora de Londres y luego vuelve a Madrid (comandos debajo).
- **Tiene que pasar:** Si el paciente sigue la hora del teléfono, el aviso se mueve a la hora local. Si tiene una zona fija, sigue en la suya. La pantalla muestra la misma hora a la que suena.
- **Margen:** 1 minuto.

```powershell
adb shell cmd time_zone_detector set_auto_detection_enabled false
adb shell cmd alarm set-timezone Europe/London
adb shell cmd alarm set-timezone Europe/Madrid
adb shell cmd time_zone_detector set_auto_detection_enabled true
```

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 15. Horario de verano y de invierno

- **Pasos:** Pon a mano la fecha del 27 de marzo de 2027 a las 23:50, con tomas a las 02:30 y a las 09:00 del día 28. Repite con el 30 de octubre de 2027 y las mismas horas del día 31. Mejor en un teléfono sin otros datos.
- **Tiene que pasar:** En marzo no existen las 02:30: avisa a las 03:30, una vez. En octubre las 02:30 ocurren dos veces: avisa solo la primera. La de las 09:00 suena a las 09:00 las dos veces.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

### Permisos

#### 16. Sin permiso de notificaciones

- **Pasos:** Ajustes → Aplicaciones → Mis Tomas → Notificaciones → desactivar. En Android 13 o posterior también sirve el comando de debajo. Después, vuelve a activarlo.
- **Tiene que pasar:** La app dice con claridad, al abrirla, que no puede avisar, y lleva al ajuste para arreglarlo.
- **Margen:** Al abrir la app.

```powershell
adb shell pm revoke es.jrb.mistomas android.permission.POST_NOTIFICATIONS
```

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 17. Sin permiso de alarmas exactas

- **Pasos:** Android 12 o posterior: Ajustes → Aplicaciones → Acceso especial → Alarmas y recordatorios → desactivar Mis Tomas. Si no aparece en la lista, Android no deja quitarlo: anota «no se aplica».
- **Tiene que pasar:** La app no se cierra, advierte de que los avisos pueden llegar tarde y lleva al ajuste. Al devolver el permiso, los avisos vuelven a su hora sin rehacer nada.
- **Margen:** Sin permiso, anota el retraso; con permiso, 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 18. Sin permiso de pantalla completa

- **Pasos:** Android 14 o posterior: Ajustes → Aplicaciones → Acceso especial → Notificaciones a pantalla completa → desactivar Mis Tomas.
- **Tiene que pasar:** El aviso suena igual y aparece como notificación con sus botones.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

### Uso por personas mayores

#### 19. Doble toque por temblor

- **Pasos:** Toca muy rápido 2, 3 y 5 veces el botón de «tomada», en el aviso y dentro de la app.
- **Tiene que pasar:** Se apunta una sola toma y se descuenta una sola dosis. No se marca por accidente la siguiente.
- **Margen:** No se aplica.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 20. Deshacer

- **Pasos:** Marca una toma por error y deshazla. Repite cerrando y abriendo la app.
- **Tiene que pasar:** La toma vuelve a estar pendiente, y las existencias, como antes. La pantalla de aviso no se cierra al deshacer. Si aún toca y no se contesta, vuelve a sonar pasados los minutos elegidos para «Recordar más tarde».
- **Margen:** No se aplica.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 21. Letra al 200 % y pantalla al máximo

- **Pasos:** Ajustes → Accesibilidad (o Pantalla): tamaño de letra y tamaño de visualización al máximo. Recorre todas las pantallas y un aviso. En teléfonos cuyo menú no llega al 200 %, usa el comando.
- **Tiene que pasar:** Se lee todo, no se corta ningún nombre ni dosis y se llega a todos los botones, deslizando si hace falta.
- **Margen:** No se aplica.

```powershell
adb shell settings put system font_scale 2.0
adb shell settings put system font_scale 1.0   # volver a la normalidad
```

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 22. TalkBack

- **Pasos:** Activa TalkBack. Sin mirar la pantalla: contesta un aviso, crea una medicina y mira el historial.
- **Tiene que pasar:** Lee paciente, medicina, dosis y hora en un orden lógico. Todos los botones dicen para qué sirven.
- **Margen:** No se aplica.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

### Internet, actualizaciones y copias

#### 23. Sin internet

- **Pasos:** Modo avión un día entero, incluido un reinicio.
- **Tiene que pasar:** Todo funciona y los avisos llegan. No aparecen errores de conexión salvo al buscar actualizaciones a mano.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 24. Actualizar conservándolo todo

- **Pasos:** Con la versión anterior instalada, crea 2 pacientes, historial, una toma pospuesta y otra para dentro de 30 minutos. Actualiza desde la app y **no la abras** después.
- **Tiene que pasar:** Suenan la pospuesta y la de 30 minutos. Al abrir, siguen los pacientes, las medicinas, el historial y los ajustes.
- **Margen:** 2 minutos.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 25. Se corta la descarga

- **Pasos:** Empieza a descargar una actualización y activa el modo avión a la mitad. Después, vuelve a conectar y reintenta.
- **Tiene que pasar:** Lo explica con palabras sencillas, no ofrece instalar y permite reintentar. Los avisos siguen.
- **Margen:** No se aplica.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 26. Descarga corrupta

- **Pasos:** Sigue «Preparar la descarga corrupta», al final de esta página.
- **Tiene que pasar:** Rechaza el archivo, no abre el instalador y la versión instalada sigue funcionando.
- **Margen:** No se aplica.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 27. Copia y restauración en otro móvil

- **Pasos:** Haz una copia con contraseña y pásala a otro teléfono con la app recién instalada. Prueba primero una contraseña equivocada y luego la buena.
- **Tiene que pasar:** Con la equivocada, lo dice y no cambia nada. Con la buena, aparecen todos los pacientes, medicinas e historial, y suena una toma creada para 10 minutos después sin tocar nada más. La app dice de cuándo es la copia. Lo que ya había tocado y no estaba contestado sale «Sin marcar» y no se ofrece para tomar.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

### Ahorro extremo

#### 28. Ahorro de batería general

- **Pasos:** Activa el ahorro de batería del teléfono (el normal, no el extremo) y repite el caso 1.
- **Tiene que pasar:** Suena igual.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 29. App sin usar varios días

- **Pasos:** No abras la app durante 3 días, contestando solo desde los avisos. Para una prueba rápida, pon el grupo `rare` con el comando de arriba y repite el caso 1.
- **Tiene que pasar:** Sigue sonando todos los días.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 30. Batería agotada

- **Pasos:** Deja que se apague por falta de batería, con una toma en medio. Cárgalo, enciéndelo y desbloquéalo.
- **Tiene que pasar:** Si el teléfono pide PIN, ya antes de escribirlo sale «Es la hora de una medicina». Al desbloquear se ve cuál es, y las siguientes llegan a su hora. Fíjate en si arrancó con la fecha mal y se puso en hora solo: también entonces tiene que avisar.
- **Margen:** 2 minutos tras desbloquear.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

#### 31. Forzar detención (limitación de Android)

- **Pasos:** Crea una toma para dentro de 10 minutos. Ajustes → Aplicaciones → Mis Tomas → Forzar detención, o el comando. Espera; después abre la app.
- **Tiene que pasar:** **No va a sonar**: Android anula todos los avisos de una app detenida así hasta que alguien la abre. No es un fallo de la app. Al abrirla, enseña la toma pendiente y los avisos siguientes vuelven a sonar.
- **Margen:** 1 minuto, después de abrirla.

```powershell
adb shell am force-stop es.jrb.mistomas
```

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

Quitar la app de Recientes (caso 4) no es lo mismo que forzar su detención (caso 31). En algunos teléfonos, la suspensión profunda o los «limpiadores» de memoria sí hacen algo parecido a forzarla: por eso importan los ajustes de cada marca.

#### 32. Apagar la pantalla con el aviso flotante

- **Pasos:** Con el teléfono en uso, espera a que salga el aviso como una tarjeta arriba. Sin tocarla, apaga la pantalla. No contestes.
- **Tiene que pasar:** La notificación sigue ahí. Puede que la pantalla se encienda sin abrir el aviso: es cosa de Android. A los 10 minutos vuelve a sonar.
- **Margen:** 1 minuto.

- [ ] Samsung:
- [ ] Xiaomi:
- [ ] Pixel:

## Preparar la descarga corrupta

Se hace con la versión de pruebas, que se instala aparte (`es.jrb.mistomas.debug`) y no toca los datos de la normal. El teléfono descarga del ordenador un archivo que no coincide con lo anunciado.

```powershell
cd C:\Users\cjrui\REPOS\MisTomas
.\gradlew.bat :app:assembleDebug "-PupdateUrl=http://localhost:8000/latest.json"
adb install -r app\build\outputs\apk\debug\app-debug.apk

$carpeta = "$env:TEMP\mistomas-corrupta"
New-Item -ItemType Directory -Force $carpeta
Copy-Item app\build\outputs\apk\debug\app-debug.apk "$carpeta\mala.apk"
$datos = [ordered]@{
  versionCode = 990000; versionName = "99.0.0"; sha256 = "0" * 64
  apkUrl = "http://localhost:8000/mala.apk"; mandatory = $false; changelog_es = "Prueba"
  size = (Get-Item "$carpeta\mala.apk").Length
}
[IO.File]::WriteAllText("$carpeta\latest.json", ($datos | ConvertTo-Json))

adb reverse tcp:8000 tcp:8000
python -m http.server 8000 --bind 127.0.0.1 --directory $carpeta
```

En el teléfono, busca actualizaciones y descárgala. Al terminar, pulsa Ctrl+C en el ordenador y ejecuta:

```powershell
adb reverse --remove tcp:8000
adb uninstall es.jrb.mistomas.debug
```

## Qué vale en un emulador y qué no

| En un emulador sí | Solo en un teléfono de verdad |
| --- | --- |
| Reposo simulado (3) y grupo de ahorro (29) | La noche entera sin cable (2) y la batería agotada (30) |
| Reinicios en Android sin modificar (5, 6) | Reinicios en Samsung y Xiaomi, con su inicio automático |
| Hora, zona y cambio de horario (13 a 15) | Aplicaciones en suspensión, limpiadores y ahorros de cada marca |
| Permisos (16 a 18), posponer y repetir (9, 10) | Que el sonido y la vibración basten para despertar a alguien |
| Letra grande (21) y doble toque simulado (19) | El temblor real, y la lectura con la vista de quien lo usará |
| Sin internet, actualización y descargas (23 a 26) | El instalador de cada marca y el Bloqueador automático de Samsung |
| Copia y restauración entre dos emuladores (27) | Pasar la copia entre dos teléfonos como lo hará la familia |

Un emulador con Android sin modificar se parece bastante a un Pixel, pero **no dice nada sobre Samsung ni Xiaomi**.
