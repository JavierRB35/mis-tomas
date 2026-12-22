package es.jrb.mistomas.pantallas

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import es.jrb.mistomas.BuildConfig
import es.jrb.mistomas.avisos.Notificaciones
import es.jrb.mistomas.data.Ajustes
import es.jrb.mistomas.data.CifradoCopia
import es.jrb.mistomas.data.CopiaException
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.ValoresAjustes
import es.jrb.mistomas.data.hora
import es.jrb.mistomas.ui.BotonGrande
import es.jrb.mistomas.ui.BotonSecundario
import es.jrb.mistomas.ui.Dialogo
import es.jrb.mistomas.ui.FilaInterruptor
import es.jrb.mistomas.ui.FilaMenu
import es.jrb.mistomas.ui.Letra
import es.jrb.mistomas.ui.Opcion
import es.jrb.mistomas.ui.Pantalla
import es.jrb.mistomas.ui.Tarjeta
import es.jrb.mistomas.ui.Titulo
import es.jrb.mistomas.ui.colores
import es.jrb.mistomas.updater.UpdateState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

@Composable
fun PantallaAjustes(ir: (String) -> Unit, onVolver: () -> Unit) {
    val app = app
    val c = LocalContext.current
    val v by app.ajustes.valores.collectAsState(ValoresAjustes())
    // Cambiar los minutos cambia las alarmas ya puestas.
    fun poner(aviso: Boolean = false, f: suspend Ajustes.() -> Unit) { app.alcance.launch { app.ajustes.f(); if (aviso) app.avisos.procesar() } }
    Pantalla("Ajustes", onVolver) {
        Titulo("«Recordar más tarde» espera")
        for (m in listOf(10, 15)) Opcion("$m minutos", v.posponerMin == m, { poner { posponer(m) } })
        Titulo("Si nadie contesta, repetir")
        for ((n, t) in listOf(0 to "No repetir", 3 to "3 veces más", 6 to "6 veces más")) Opcion(t, v.repeticiones == n, { poner(true) { repeticiones(n) } })
        if (v.repeticiones > 0) for (m in listOf(5, 10, 15)) Opcion("Cada $m minutos", v.repetirMin == m, { poner(true) { repetir(m) } })
        Titulo("Sonido")
        FilaMenu("Sonido del aviso", "Elegir la música y la vibración") {
            c.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Notificaciones.CANAL_TOMAS))
        }
        FilaInterruptor("Pitido al marcar una toma", v.sonidoAlConfirmar) { poner { sonido(it) } }
        FilaInterruptor("Vibrar al marcar una toma", v.vibrarAlConfirmar) { poner { vibrar(it) } }
        Titulo("Otros")
        FilaMenu("Clave para configurar", if (v.pin == null) "No hay clave" else "Hay una clave de 4 números") { ir("pin") }
        FilaMenu("Mejoras de la aplicación", "Tiene la versión ${BuildConfig.VERSION_NAME}") { ir("actualizacion") }
        Text("Mis Tomas ayuda a recordar. No sustituye el consejo de su médico o farmacéutico.", style = Letra.texto)
    }
}

@Composable
fun PantallaPin(onVolver: () -> Unit) {
    val app = app
    val v by app.ajustes.valores.collectAsState(null)
    var pin by rememberSaveable { mutableStateOf("") }
    Pantalla("Clave para configurar", onVolver, pie = {
        BotonGrande("Guardar la clave", { app.alcance.launch { app.ajustes.ponerPin(pin) }; onVolver() }, activo = pin.length == 4)
    }) {
        Text("Cuatro números para que nadie cambie las medicinas sin querer. Marcar una toma nunca pide clave.", style = Letra.texto)
        Campo("Cuatro números", pin, { n -> pin = n.filter { it in '0'..'9' }.take(4) }, teclado = KeyboardType.NumberPassword)
        if (v?.pin != null) BotonSecundario("Quitar la clave", { app.alcance.launch { app.ajustes.ponerPin(null) }; onVolver() })
    }
}

/** Puerta del modo cuidador cuando hay clave. */
@Composable
fun PantallaPedirPin(guardado: String, onAbrir: () -> Unit, onVolver: () -> Unit) {
    val app = app
    var pin by rememberSaveable { mutableStateOf("") }
    var mal by rememberSaveable { mutableStateOf(false) }
    var olvidada by rememberSaveable { mutableStateOf(false) }
    var palabra by rememberSaveable { mutableStateOf("") }
    Pantalla("Clave", onVolver) {
        if (!olvidada) {
            Campo("Escriba los cuatro números", pin, { n ->
                pin = n.filter { it in '0'..'9' }.take(4)
                if (pin.length == 4) { if (Ajustes.pinCorrecto(guardado, pin)) onAbrir() else { mal = true; pin = "" } }
            }, teclado = KeyboardType.NumberPassword)
            if (mal) Text("Esa no es la clave. Pruebe otra vez.", style = Letra.destacado)
            BotonSecundario("He olvidado la clave", { olvidada = true })
        } else {
            // La clave evita despistes, no ataques: perderla no debe dejar a nadie sin poder cambiar una pauta.
            Text("Para quitar la clave, escriba la palabra CUIDADOR.", style = Letra.destacado)
            Campo("Escriba CUIDADOR", palabra, { palabra = it })
            BotonGrande("Quitar la clave y entrar", { app.alcance.launch { app.ajustes.ponerPin(null) }; onAbrir() }, activo = palabra.trim().equals("cuidador", true))
        }
    }
}

@Composable
fun PantallaPersonas(pacientes: List<Paciente>, ir: (String) -> Unit, onVolver: () -> Unit) = Pantalla("Personas", onVolver) {
    for (p in pacientes) FilaMenu(p.nombre, "Cambiar nombre, foto o color") { ir("persona/${p.id}") }
    BotonGrande("+ Añadir a otra persona", { ir("persona/0") })
}

@Composable
fun PantallaViaje(p: Paciente, onVolver: () -> Unit) {
    val app = app
    val v by app.ajustes.valores.collectAsState(ValoresAjustes())
    val aqui = ZoneId.systemDefault()
    val casa = v.zonaCasa ?: aqui.id
    fun hora(z: String) = ZonedDateTime.now(ZoneId.of(z)).toLocalTime().toString().take(5)
    Pantalla("Viajes y cambio de hora", onVolver, { CabeceraPersona(p, "Modo cuidador") }) {
        Text("¿Con qué hora se avisa a ${p.nombre}?", style = Letra.destacado)
        Opcion("Con la hora de donde esté (ahora, ${hora(aqui.id)})", p.zona == null, { app.alcance.launch { app.repo.fijarZona(p.id, null) } })
        Opcion("Con la hora de casa (ahora, ${hora(casa)})", p.zona != null, { app.alcance.launch { app.repo.fijarZona(p.id, casa) } })
        Tarjeta {
            Text("En viajes cortos suele ser más fácil seguir con la hora de casa. En viajes largos, pregunte al médico cómo pasar a la hora del destino.", style = Letra.texto)
            Text("El cambio de hora de verano e invierno se hace solo.", style = Letra.texto)
        }
        if (casa != aqui.id) BotonSecundario("Mi casa está ahora aquí", { app.alcance.launch { app.ajustes.zonaCasa(aqui.id); if (p.zona != null) app.repo.fijarZona(p.id, aqui.id) } })
    }
}

private data class Revision(val titulo: String, val bien: Boolean, val explicacion: String, val arreglar: Intent?, val grave: Boolean = true)

@SuppressLint("BatteryLife") // Avisar a la hora es la función de la app: es el uso permitido de esta exención.
private fun revisar(c: Context): List<Revision> {
    val paquete = "package:${c.packageName}".toUri()
    val nm = c.getSystemService(NotificationManager::class.java)
    val canal = nm.getNotificationChannel(Notificaciones.CANAL_TOMAS)
    return listOfNotNull(
        Revision("Permiso para avisar", nm.areNotificationsEnabled() && canal?.importance != NotificationManager.IMPORTANCE_NONE,
            "Sin él no suena nada.", Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Revision("Avisar a la hora exacta", c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms(),
            "Sin él, el aviso puede llegar tarde.", Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, paquete)) else null,
        Revision("Ahorro de batería apartado", c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
            "El teléfono podría dormir la aplicación.", Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, paquete), grave = false),
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) Revision("Aviso a pantalla completa", nm.canUseFullScreenIntent(),
            "Para que se vea con el teléfono bloqueado.", Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, paquete), grave = false) else null,
        Revision("Volumen de alarma", c.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) > 0,
            "Está a cero: el aviso no se oiría.", Intent(Settings.ACTION_SOUND_SETTINGS)),
    )
}

/** Sólo lo que deja a la persona sin aviso a su hora; la batería se ve en su pantalla. */
fun noPuedeAvisar(c: Context) = revisar(c).any { it.grave && !it.bien }

@Composable
fun PantallaFiabilidad(onVolver: () -> Unit) {
    val c = LocalContext.current
    val app = app
    var vuelta by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vuelta++; app.alcance.launch { app.avisos.procesar() } }
    val lista = remember(vuelta) { revisar(c) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vuelta++ }
    var fallo by remember { mutableStateOf(false) }
    fun abrir(i: Intent) { fallo = runCatching { c.startActivity(i) }.isFailure }
    Pantalla("Que no falle ningún aviso", onVolver) {
        if (lista.all { it.bien }) Tarjeta(par = colores.bien) { Text("✓ Todo está bien puesto", style = Letra.titulo) }
        for (r in lista) if (!r.bien) Tarjeta(par = colores.atencion) {
            Text(r.titulo, style = Letra.titulo)
            Text(r.explicacion, style = Letra.texto)
            BotonGrande("Arreglarlo", {
                val pedir = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && r === lista[0] &&
                    c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                    (c as? android.app.Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS) == true
                if (pedir) permiso.launch(Manifest.permission.POST_NOTIFICATIONS) else r.arreglar?.let(::abrir)
            })
        }
        consejoFabricante()?.let { (titulo, pasos) ->
            Tarjeta { Text(titulo, style = Letra.titulo); pasos.forEachIndexed { i, s -> Text("${i + 1}. $s", style = Letra.texto) } }
            BotonSecundario("Abrir los ajustes de esta aplicación", { abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${c.packageName}".toUri())) })
        }
        if (fallo) Text("No se ha podido abrir. Búsquelo en los Ajustes del teléfono.", style = Letra.destacado)
        Text("Si cierra la aplicación con «Forzar detención», el teléfono no deja que avise hasta que la abra otra vez.", style = Letra.texto)
    }
}

/** Ajustes propios de cada marca que Android no deja comprobar ni cambiar desde una aplicación. */
private fun consejoFabricante(): Pair<String, List<String>>? = when (Build.MANUFACTURER.lowercase()) {
    "samsung" -> "En su Samsung" to listOf(
        "Abra Ajustes, Batería, Límites de uso en segundo plano.",
        "Entre en «Aplicaciones que nunca se suspenden» y añada Mis Tomas.",
        "Compruebe que no está en «Aplicaciones en suspensión».",
    )
    "xiaomi", "redmi", "poco" -> "En su Xiaomi" to listOf(
        "En los ajustes de esta aplicación, active «Inicio automático».",
        "En «Ahorro de batería», elija «Sin restricciones».",
        "En «Otros permisos», permita «Mostrar en pantalla de bloqueo» y «Abrir ventanas nuevas en segundo plano».",
    )
    "huawei", "honor", "oppo", "realme", "oneplus", "vivo" -> "En su teléfono" to listOf(
        "En los ajustes de batería de esta aplicación, permita que funcione en segundo plano y que se inicie sola.",
    )
    else -> null
}

@Composable
fun PantallaCopia(onVolver: () -> Unit) {
    val app = app
    var modo by rememberSaveable { mutableStateOf("") }
    // Las contraseñas no se guardan al girar la pantalla ni en ningún otro sitio.
    var clave by remember { mutableStateOf("") }
    var clave2 by remember { mutableStateOf("") }
    var origen by rememberSaveable { mutableStateOf<String?>(null) }
    var mensaje by rememberSaveable { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    var confirmar by remember { mutableStateOf(false) }

    BackHandler(modo.isNotEmpty()) { modo = "" }

    fun trabajar(hecho: String, f: suspend () -> String?) {
        ocupado = true
        // En el alcance de la app: salir de la pantalla no puede dejar una recuperación a medias.
        app.alcance.launch {
            mensaje = try { val nota = f(); modo = ""; nota ?: hecho } catch (e: CopiaException) { e.message } catch (e: java.io.IOException) { "No se ha podido leer o guardar el archivo." }
            catch (e: SecurityException) { "No se ha podido leer o guardar el archivo." }
            clave = ""; clave2 = ""; ocupado = false
        }
    }
    val guardar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        // Si el teléfono cerró la pantalla mientras se elegía el sitio, la contraseña ya no está: no se deja un archivo vacío.
        if (clave.length < CifradoCopia.MIN_CLAVE) {
            runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
            mensaje = "No se ha guardado la copia. Escriba otra vez la contraseña."
        } else trabajar("Copia guardada. Apunte la contraseña en un lugar seguro: sin ella no se puede recuperar.") {
            val texto = withContext(Dispatchers.Default) { app.copias.crear(clave) }
            withContext(Dispatchers.IO) { (app.contentResolver.openOutputStream(uri, "wt") ?: throw java.io.IOException()).use { it.write(texto.toByteArray()) } }
            null
        }
    }
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> if (uri != null) { origen = uri.toString(); modo = "recuperar"; mensaje = null } }

    Pantalla("Copia de seguridad", { if (modo.isEmpty()) onVolver() else modo = "" }) {
        mensaje?.let { Tarjeta(par = colores.atencion) { Text(it, style = Letra.destacado) } }
        when (modo) {
            "guardar" -> {
                Text("Invente una contraseña de al menos ${CifradoCopia.MIN_CLAVE} letras o números. Hará falta para recuperar la copia.", style = Letra.texto)
                Campo("Contraseña", clave, { clave = it }, teclado = KeyboardType.Password)
                Campo("Escríbala otra vez", clave2, { clave2 = it }, teclado = KeyboardType.Password)
                if (clave2.isNotEmpty() && clave != clave2) Text("No son iguales.", style = Letra.destacado)
                BotonGrande("Elegir dónde guardarla", { guardar.launch("MisTomas-${LocalDate.now()}.json") }, activo = !ocupado && clave.length >= CifradoCopia.MIN_CLAVE && clave == clave2)
            }
            "recuperar" -> {
                Campo("Contraseña de la copia", clave, { clave = it }, teclado = KeyboardType.Password)
                BotonGrande("Recuperar", { confirmar = true }, activo = !ocupado && clave.isNotEmpty())
            }
            else -> {
                Text("Guarda en un archivo las personas, las medicinas y el historial, protegido con una contraseña. Sirve para cambiar de teléfono.", style = Letra.texto)
                BotonGrande("Guardar una copia", { mensaje = null; modo = "guardar" })
                BotonSecundario("Recuperar una copia", { abrir.launch(arrayOf("*/*")) })
            }
        }
        if (ocupado) { Text("Un momento…", style = Letra.destacado); LinearProgressIndicator(Modifier.fillMaxWidth()) }
    }
    if (confirmar) Dialogo(
        "¿Cambiar lo que hay ahora?", "Se quitarán las personas, medicinas e historial de este teléfono y se pondrán los de la copia.",
        "Sí, recuperar la copia", {
            confirmar = false
            val uri = origen!!.toUri(); val c = clave
            trabajar("Copia recuperada.") {
                val texto = withContext(Dispatchers.IO) { (app.contentResolver.openInputStream(uri) ?: throw java.io.IOException()).use { it.readBytes().decodeToString() } }
                val contenido = withContext(Dispatchers.Default) { CifradoCopia.descifrar(texto, c) }
                app.copias.restaurar(contenido)
                app.repo.cerrarTrasRestaurar()
                "Copia recuperada" + (contenido.creada?.hora()?.let { " del ${it.toLocalDate().format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))} a las ${it.toLocalTime()}" } ?: "") +
                    ". Lo que se tomó después no consta: mire el historial y corríjalo antes de la próxima toma, y revise cuántas quedan en casa."
            }
        }, "No", { confirmar = false }, colores.peligro,
    )
}

@Composable
fun PantallaActualizacion(onVolver: () -> Unit) {
    val app = app
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    val estado by app.updater.state.collectAsState()
    var pedirPermiso by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (app.updater.state.value is UpdateState.Idle) app.alcance.launch { app.updater.check() } }
    // Durante la instalación no hay avisos: mejor no empezarla con una toma por contestar o a punto de sonar.
    val tomaCerca by produceState(false) { value = app.repo.tomaCerca(20) }
    Pantalla("Mejoras de la aplicación", onVolver) {
        Text("Tiene la versión ${BuildConfig.VERSION_NAME}.", style = Letra.texto)
        when (val s = estado) {
            is UpdateState.Idle -> {}
            is UpdateState.Checking -> { Text("Mirando si hay mejoras…", style = Letra.destacado); LinearProgressIndicator(Modifier.fillMaxWidth()) }
            is UpdateState.UpToDate -> Tarjeta(par = colores.bien) { Text("✓ Tiene la última versión", style = Letra.titulo) }
            is UpdateState.Available -> {
                Novedades(s.info.versionName, s.info.changelogEs, s.info.mandatory)
                BotonGrande("Descargar", { app.alcance.launch { app.updater.download(s.info) } })
            }
            is UpdateState.Downloading -> {
                Text("Descargando. Puede seguir usando la aplicación.", style = Letra.destacado)
                val n = s.progress
                if (n == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else LinearProgressIndicator({ n }, Modifier.fillMaxWidth())
            }
            is UpdateState.Ready -> {
                Novedades(s.info.versionName, s.info.changelogEs, s.info.mandatory)
                Text("El teléfono le preguntará si quiere actualizar. Pulse «Actualizar». Sus datos no se borran.", style = Letra.texto)
                if (tomaCerca) Tarjeta(par = colores.atencion) { Text("Hay una toma ahora o dentro de poco. Mejor instale después de marcarla.", style = Letra.destacado) }
                BotonGrande("Instalar", {
                    if (!app.updater.canInstall()) pedirPermiso = true
                    else alcance.launch(Dispatchers.IO) {
                        // Por si esa versión se ha retirado. Sin internet vale la descargada, que ya está comprobada.
                        val r = app.updater.check()
                        if (r is UpdateState.Ready) app.updater.install(c, r) else if (r is UpdateState.Error) app.updater.install(c, s)
                    }
                })
            }
            is UpdateState.Error -> Tarjeta(par = colores.atencion) { Text(s.message, style = Letra.destacado) }
        }
        if (estado is UpdateState.Idle || estado is UpdateState.UpToDate || estado is UpdateState.Error)
            BotonSecundario("Mirar si hay mejoras", { app.alcance.launch { app.updater.check() } })
    }
    if (pedirPermiso) Dialogo(
        "Falta un permiso", "El teléfono pide su permiso para que Mis Tomas pueda ponerse al día. En la pantalla siguiente active «Permitir» y vuelva aquí.",
        "Ir a darlo", { pedirPermiso = false; c.startActivity(app.updater.permissionIntent()) }, "Ahora no", { pedirPermiso = false },
    )
}

@Composable
private fun Novedades(version: String, cambios: String, importante: Boolean) = Tarjeta(par = if (importante) colores.atencion else colores.tarjeta) {
    Text(if (importante) "Mejora importante: versión $version" else "Hay una versión nueva: $version", style = Letra.titulo)
    if (cambios.isNotBlank()) Text(cambios, style = Letra.texto)
}
