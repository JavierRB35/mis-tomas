# Publicar Mis Tomas

Los pasos 1 a 4 se hacen **una sola vez**. Después, para cada versión, basta con el paso 5.

Hay dos repositorios en GitHub:

| Repositorio | Quién lo ve | Qué contiene |
| --- | --- | --- |
| `JavierRB35/mis-tomas` | Todo el mundo (público) | El código. Nunca pongas aquí claves, contraseñas ni datos reales de nadie |
| `JavierRB35/mis-tomas-updates` | Todo el mundo (público) | Solo las APK firmadas, para que los teléfonos puedan descargarlas |

Los comandos se escriben en PowerShell, dentro de la carpeta del proyecto:

```powershell
cd C:\Users\cjrui\REPOS\MisTomas
```

## Camino corto: el asistente

Hace los pasos 1 y 4 en un minuto. Solo tienes que elegir la contraseña:

```powershell
pwsh -ExecutionPolicy Bypass -File C:\Users\cjrui\REPOS\MisTomas\scripts\preparar_firma.ps1
```

Se puede repetir: si la clave ya existe, usa esa y no la cambia. Al acabar, copia el archivo de la clave a dos sitios fuera del ordenador y sigue en el paso 5.

## 1. Crear la clave de firma

La clave demuestra a los teléfonos que una actualización es tuya.

> **Si pierdes la clave o su contraseña, no podrás volver a actualizar la app.** Habría que desinstalarla e instalar otra, y en cada teléfono se perdería lo que no estuviera en una copia de seguridad.

```powershell
New-Item -ItemType Directory -Force C:\Users\cjrui\AndroidSigning
keytool -genkeypair -keystore C:\Users\cjrui\AndroidSigning\mistomas-release.p12 -storetype PKCS12 -alias mistomas -keyalg RSA -keysize 4096 -validity 10950
```

- Te pedirá una contraseña dos veces. Elígela tú: larga, solo con letras sin acentos y números. No se ve mientras la escribes.
- Después pregunta nombre, organización, ciudad… Puedes poner solo tu nombre y pulsar Intro en lo demás. Ese nombre queda visible dentro de la APK. Al final, confirma con `si` (o `yes`, si pregunta en inglés).
- Si dice que `keytool` no se reconoce, cierra PowerShell, ábrelo de nuevo y repite. Si sigue igual, falta instalar Java (JDK 17).
- Si dice que el alias ya existe, **para**: ya hay una clave creada. No la borres.

Ahora mismo, antes de seguir:

1. Guarda la contraseña en tu gestor de contraseñas.
2. Copia `mistomas-release.p12` a dos sitios fuera de este ordenador (por ejemplo, una memoria USB guardada en un cajón y otro disco).
3. No la mandes por correo ni por WhatsApp, ni la pongas dentro de la carpeta del proyecto.

## 2. Crear los dos repositorios

```powershell
gh auth status
gh repo create JavierRB35/mis-tomas --public
gh repo create JavierRB35/mis-tomas-updates --public --add-readme --description "Descargas de la app Mis Tomas"
```

El segundo tiene que llevar ese README: GitHub no deja publicar en un repositorio totalmente vacío.

Sube el código. Si ya se guardó antes (hay algún commit), sáltate las líneas `git add` y `git commit`:

```powershell
git add .
git status
git commit -m "Primera version"
git remote add origin https://github.com/JavierRB35/mis-tomas.git
git push -u origin main
git switch -c develop
git push -u origin develop
```

Antes del `commit`, mira la lista que enseña `git status`: no debe aparecer ningún archivo `.p12`, `.jks` ni `.password`. La rama principal en GitHub tiene que seguir siendo `main`.

Recomendable: en `mis-tomas-updates`, entra en **Settings → General → Releases** y activa **Enable release immutability** si aparece. Así GitHub tampoco deja cambiar una versión ya publicada.

## 3. Crear el permiso para publicar (opcional)

Sin este permiso, GitHub prueba, compila y firma cada versión, y el último paso se da desde el ordenador (punto 7 del paso 5). Con él, GitHub lo hace todo, pero hay que renovarlo cada año. Si lo quieres, el asistente te guía añadiendo `-ConPermiso` al final de su línea. A mano es así:

El repositorio del código necesita un permiso (un «token») para dejar las APK en el de descargas.

1. En GitHub, pulsa tu foto → **Settings → Developer settings → Personal access tokens → Fine-grained tokens → Generate new token**.
2. Nombre: `mis-tomas-publicar`. Caducidad: la que prefieras, hasta un año. **Apunta la fecha en el calendario**: cuando caduque habrá que repetir este paso.
3. **Repository access**: *Only select repositories* → solo `mis-tomas-updates`.
4. **Permissions → Repository permissions → Contents**: *Read and write*. No des ningún otro.
5. Genera el token y no cierres la página: solo se enseña una vez y hace falta en el paso siguiente.

## 4. Guardar los secretos y la variable

Se guardan en el repositorio **del código**, `mis-tomas`. Aunque sea público, GitHub los cifra y no se los enseña a nadie.

| Nombre | Tipo | Qué es |
| --- | --- | --- |
| `KEYSTORE_BASE64` | Secreto | El archivo de la clave, convertido en texto |
| `STORE_PASSWORD` | Secreto | La contraseña del paso 1 |
| `KEY_ALIAS` | Secreto | `mistomas` (el nombre puesto en `-alias`) |
| `KEY_PASSWORD` | Secreto | La misma contraseña del paso 1 |
| `UPDATES_TOKEN` | Secreto (opcional) | El token del paso 3 |
| `SIGNING_CERT_SHA256` | Variable | La huella de tu clave. No es secreta: sirve para comprobar que se firma con la buena |

El archivo de la clave pasa directamente a GitHub, sin quedar en el portapapeles:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("C:\Users\cjrui\AndroidSigning\mistomas-release.p12")) | gh secret set KEYSTORE_BASE64 --repo JavierRB35/mis-tomas
```

Los demás los pregunta uno a uno. Pega el valor y pulsa Intro; no se ve al escribir:

```powershell
gh secret set STORE_PASSWORD --repo JavierRB35/mis-tomas
gh secret set KEY_ALIAS --repo JavierRB35/mis-tomas
gh secret set KEY_PASSWORD --repo JavierRB35/mis-tomas
```

Y, solo si hiciste el paso 3:

```powershell
gh secret set UPDATES_TOKEN --repo JavierRB35/mis-tomas
```

Para ver la huella (pide la contraseña del paso 1):

```powershell
keytool -list -v -keystore C:\Users\cjrui\AndroidSigning\mistomas-release.p12 -alias mistomas
```

Copia lo que sale detrás de `SHA256:` (parejas de letras y números separadas por dos puntos). Al ejecutar esto te lo pregunta; pégalo ahí:

```powershell
gh variable set SIGNING_CERT_SHA256 --repo JavierRB35/mis-tomas
```

Comprueba que están los cuatro secretos (cinco con el permiso) y la variable:

```powershell
gh secret list --repo JavierRB35/mis-tomas
gh variable list --repo JavierRB35/mis-tomas
```

## 5. Publicar una versión

Ejemplo con la `0.2.0`. Para la primera, `0.1.0`, el número y los cambios ya están escritos: empieza en el punto 3.

1. En la rama `develop`, cambia el número en `gradle.properties`: `appVersionName=0.2.0`. Tiene que ser mayor que el anterior.
2. Crea `docs/cambios/0.2.0.md` con lo nuevo, en frases cortas que empiecen por `- `. Es lo que se lee en el teléfono. Si es una versión importante, pon como primera línea `obligatoria: si`: la app insistirá más, pero seguirá avisando de las tomas aunque no se actualice.

   ```powershell
   git switch develop
   git pull
   git add gradle.properties docs/cambios/0.2.0.md
   git commit -m "Version 0.2.0"
   git push
   ```

3. Prueba la app en un teléfono de verdad con [PRUEBAS_DISPOSITIVOS.md](PRUEBAS_DISPOSITIVOS.md).
4. Pasa los cambios a `main` y espera a que todas las comprobaciones salgan en verde:

   ```powershell
   gh pr create --base main --head develop --title "Version 0.2.0" --body "Publicar la 0.2.0"
   gh pr checks develop --watch
   gh pr merge develop --merge
   ```

   Si aún no hay diferencias entre `develop` y `main` (la primera vez), GitHub dirá que no hay nada que unir: sigue con el punto 5.

5. Pon la etiqueta. Esto pone en marcha la publicación:

   ```powershell
   git switch main
   git pull
   git tag v0.2.0
   git push origin v0.2.0
   ```

6. Míralo en la pestaña **Actions** de `mis-tomas`, en «Publicar versión». Tienen que salir en verde «Comprobar», «Migraciones, tests y lint» y «Compilar y firmar».
7. Publica lo que GitHub ha firmado. **Aquí es cuando los teléfonos pueden verla.** Con el permiso del paso 3 no hace falta: lo hace GitHub solo.

   ```powershell
   & "C:\Program Files\Git\bin\bash.exe" scripts/publicar.sh v0.2.0
   ```

   Tiene que acabar diciendo «Publicada la versión 0.2.0 y comprobada su descarga».
8. Vuelve a la rama de trabajo con `git switch develop`.

La primera vez, instala la app en cada teléfono desde esta página, tocando el archivo `.apk`:
<https://github.com/JavierRB35/mis-tomas-updates/releases/latest>

El archivo `.aab` (solo serviría para Google Play) no se publica en las descargas: queda 90 días en la ejecución de **Actions** de `mis-tomas`, en `aab-y-mapping`. Como el repositorio es público, cualquiera con cuenta de GitHub puede bajarlo; no contiene claves ni datos de nadie.

## 6. Si algo falla

Mientras falle antes de «Publicar en el canal público», los teléfonos no ven nada. Abre la ejecución en **Actions** y busca la línea roja.

| Mensaje | Qué hacer |
| --- | --- |
| Falta el secreto… / Falta la variable… | Repite el paso 4 con ese nombre y pulsa **Re-run all jobs** |
| SIGNING_CERT_SHA256 está vacía o mal copiada | Copia otra vez la huella y pulsa **Re-run all jobs** |
| Está firmada con otra clave | **No cambies la huella para que pase.** Comprueba que subiste `mistomas-release.p12` y no la clave de otra app |
| El tag es… pero gradle.properties dice… | La etiqueta no corresponde al número. Mira «Quitar una etiqueta» más abajo |
| Apunta a un commit que no está en main | Falta el punto 4 del paso 5. Quita la etiqueta, une los cambios y ponla otra vez |
| El versionCode… no es mayor que el publicado | Esa versión, o una posterior, ya está publicada. Usa un número más alto |
| En el canal ya existe v… | Hay una versión igual o más nueva, aunque la retiraras. Usa un número mayor que todas |
| No se pudo consultar la versión publicada | Suele ser un fallo pasajero de internet. Espera un rato y pulsa **Re-run failed jobs** |
| Hay versiones publicadas, pero no se encuentra su latest.json | Alguien publicó o borró algo a mano en `mis-tomas-updates`. No sigas sin aclararlo |
| Error 401 o 403 en «Publicar» | El token ha caducado o le falta permiso. Repite el paso 3, guarda `UPDATES_TOKEN` y pulsa **Re-run failed jobs**, o bórralo y publica desde el ordenador |
| Lo subido no coincide con lo compilado | No se ha publicado. Pulsa **Re-run failed jobs** |
| Tests, lint o migraciones en rojo | Hay un error en la app. Se corrige en `develop` y se publica con un número nuevo |

También puedes reintentar una etiqueta que ya existe, desde el principio:

```powershell
gh workflow run release.yml --repo JavierRB35/mis-tomas --ref v0.2.0 -f tag=v0.2.0
```

### Quitar una etiqueta

Solo si esa versión **no llegó a publicarse** en `mis-tomas-updates`:

```powershell
git tag -d v0.2.0
git push origin --delete v0.2.0
```

### Falla la última comprobación («Descargar lo publicado»)

Aquí la versión **ya está publicada**. No pulses «Re-run»: diría que ya existe. Espera diez minutos y compruébala tú:

```powershell
$v = Invoke-RestMethod https://github.com/JavierRB35/mis-tomas-updates/releases/latest/download/latest.json
$v
Invoke-WebRequest $v.apkUrl -OutFile "$env:TEMP\MisTomas.apk"
(Get-FileHash "$env:TEMP\MisTomas.apk").Hash -eq $v.sha256
```

Si aparece el número nuevo y la última línea dice `True`, todo está bien. Si no, retira la versión como se explica a continuación.

### Se ha publicado una versión con un error

1. Corrige el error y publica un número **mayor**. Nunca cambies los archivos de una versión publicada.
2. Si es grave y la corrección va a tardar, borra esa publicación en `mis-tomas-updates` (**Releases → la versión → Delete**). No borres su etiqueta (tag). Los teléfonos que no la hayan instalado dejarán de verla cuando vuelvan a mirar, normalmente en un día si tienen internet. La corrección tiene que llevar un número mayor que el de la versión retirada. Los que ya la tengan seguirán con ella: Android no deja volver a una versión anterior sin desinstalar, y desinstalar borra los datos.

## 7. Lo que no se puede hacer solo

- **Alguien tiene que aceptar cada actualización en el teléfono.** La app la busca y avisa, pero la pantalla de instalar es de Android y hay que tocar «Actualizar». No se puede instalar a escondidas.
- La primera vez, Android pide permitir que Mis Tomas instale aplicaciones («Instalar aplicaciones desconocidas»). Conviene dejarlo hecho al entregar el teléfono.
- En algunos Samsung, **Ajustes → Seguridad y privacidad → Bloqueador automático** impide instalar apps de fuera de la tienda. Mientras esté activado, no se puede instalar ni actualizar Mis Tomas.
- Google Play Protect puede enseñar un aviso porque la app no viene de la tienda.
- Google está empezando a exigir, país a país, que los autores de apps de fuera de la tienda se registren y verifiquen su identidad. Comprueba si ya se aplica en España antes de repartir la app: <https://developer.android.com/developer-verification>
- Si una persona no actualiza, su app sigue funcionando y avisando con la versión que tenga.
