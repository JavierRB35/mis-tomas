package es.jrb.mistomas.pantallas

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import es.jrb.mistomas.App
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.ui.Avatar
import es.jrb.mistomas.ui.BotonGrande
import es.jrb.mistomas.ui.BotonSecundario
import es.jrb.mistomas.ui.ColoresPerfil
import es.jrb.mistomas.ui.Dialogo
import es.jrb.mistomas.ui.Letra
import es.jrb.mistomas.ui.Opcion
import es.jrb.mistomas.ui.Pantalla
import es.jrb.mistomas.ui.Titulo
import es.jrb.mistomas.ui.colores
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

@Composable
fun Campo(etiqueta: String, valor: String, onCambio: (String) -> Unit, modifier: Modifier = Modifier, teclado: KeyboardType = KeyboardType.Text, unaLinea: Boolean = true) {
    // La etiqueta va fuera y siempre visible: dentro del recuadro desaparece al escribir.
    Text(etiqueta, style = Letra.destacado)
    OutlinedTextField(
        valor, onCambio, modifier.fillMaxWidth(), textStyle = Letra.destacado, singleLine = unaLinea,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, keyboardType = teclado),
    )
}

/** Botones para hacer o elegir una foto. Se guarda reducida dentro de la app; no hace falta permiso de galería. */
@Composable
fun ElegirFoto(tiene: Boolean, onFoto: (String?) -> Unit) {
    val app = app
    val alcance = rememberCoroutineScope()
    var destino by rememberSaveable { mutableStateOf<String?>(null) }
    fun guardar(uri: Uri?) { if (uri != null) alcance.launch { guardarFoto(app, uri)?.let(onFoto) } }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { guardar(it) }
    val camara = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) guardar(destino?.toUri()) }
    BotonSecundario("Hacer una foto", {
        val f = File(app.cacheDir, "compartir").apply { mkdirs() }.resolve("foto.jpg")
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.archivos", f)
        destino = uri.toString()
        runCatching { camara.launch(uri) }
    })
    BotonSecundario("Elegir una foto guardada", { galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
    if (tiene) BotonSecundario("Quitar la foto", { onFoto(null) })
}

private suspend fun guardarFoto(app: App, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        // ImageDecoder respeta el giro de la cámara, pero es de Android 9; antes se usa la orientación EXIF.
        val mapa = Imagenes.leer(app, uri, 1000)
        val nombre = "${UUID.randomUUID()}.jpg"
        File(app.fotos, nombre).outputStream().use { mapa.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
        nombre
    }.getOrNull()
}

@Composable
fun PantallaPersona(id: Long, primera: Boolean, onHecho: (Long) -> Unit, onVolver: (() -> Unit)?) {
    val app = app
    val alcance = rememberCoroutineScope()
    var original by remember { mutableStateOf<Paciente?>(null) }
    var nombre by rememberSaveable { mutableStateOf("") }
    var color by rememberSaveable { mutableIntStateOf(0) }
    var foto by rememberSaveable { mutableStateOf<String?>(null) }
    var cargado by rememberSaveable { mutableStateOf(false) }
    var guardando by rememberSaveable { mutableStateOf(false) }
    var borrar by rememberSaveable { mutableStateOf(false) }
    // Si la pantalla se recreó mientras se guardaba (al girar el teléfono), ya está guardado.
    LaunchedEffect(Unit) { if (guardando && !primera) onVolver?.invoke() }
    LaunchedEffect(id) {
        val p = app.repo.paciente(id)
        original = p
        if (!cargado) {
            if (p != null) { nombre = p.nombre; color = p.color; foto = p.foto } else color = app.repo.listaPacientes().size % ColoresPerfil.size
            cargado = true
        }
    }
    Pantalla(
        when { primera -> "¿Quién va a usar la aplicación?"; id == 0L -> "Nueva persona"; else -> "Datos de la persona" }, onVolver,
        pie = {
            BotonGrande("Guardar", {
                if (guardando) return@BotonGrande
                guardando = true
                alcance.launch {
                    val p = (original ?: Paciente(nombre = "")).copy(nombre = nombre.trim(), color = color, foto = foto)
                    onHecho(app.alcance.async { app.repo.guardarPaciente(p) }.await())
                }
            }, activo = nombre.isNotBlank() && cargado && !guardando)
        },
    ) {
        if (primera) Text("Escriba el nombre de la persona que toma las medicinas. Después podrá añadir a más personas.", style = Letra.texto)
        Campo("Nombre", nombre, { nombre = it })
        ElegirFoto(foto != null) { foto = it }
        Titulo("Su color")
        ColoresPerfil.forEachIndexed { i, (n, _) -> Opcion(n, i == color, { color = i }) { Avatar(nombre.ifBlank { "·" }, i, app.foto(foto), 56.dp()) } }
        if (id != 0L) BotonGrande("Borrar a esta persona", { borrar = true }, par = colores.peligro)
    }
    if (borrar) Dialogo(
        "¿Borrar a ${original?.nombre}?", "Se borrarán sus medicinas y todo su historial. No se puede recuperar, salvo que tenga una copia guardada.",
        "Borrar todo", { borrar = false; alcance.launch { app.alcance.launch { app.repo.borrarPaciente(id) }.join(); onHecho(0) } }, "No borrar", { borrar = false }, colores.peligro,
    )
}

private fun Int.dp() = androidx.compose.ui.unit.Dp(toFloat())
