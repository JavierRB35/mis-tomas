package es.jrb.mistomas.pantallas

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.Informe
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.Toma
import es.jrb.mistomas.data.dosisTexto
import es.jrb.mistomas.data.estadoTexto
import es.jrb.mistomas.diaTexto
import es.jrb.mistomas.mayuscula
import es.jrb.mistomas.tic
import es.jrb.mistomas.ui.BotonGrande
import es.jrb.mistomas.ui.BotonSecundario
import es.jrb.mistomas.ui.Letra
import es.jrb.mistomas.ui.Opcion
import es.jrb.mistomas.ui.Pantalla
import es.jrb.mistomas.ui.Tarjeta
import es.jrb.mistomas.ui.Titulo
import es.jrb.mistomas.ui.colores
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Historial por día o por semana. Sólo el cuidador puede corregir o exportar. */
@Composable
fun PantallaHistorial(p: Paciente, cuidador: Boolean, onVolver: () -> Unit) {
    val app = app
    val hoy = app.repo.ahoraDe(p).toLocalDate()
    var semana by rememberSaveable { mutableStateOf(false) }
    var atras by rememberSaveable { mutableLongStateOf(0) }
    var corregir by remember { mutableStateOf<Toma?>(null) }
    var guardar by rememberSaveable { mutableStateOf(false) }
    val hasta = hoy.minusDays(if (semana) atras * 7 else atras)
    val desde = if (semana) hasta.minusDays(6) else hasta
    val tomas by remember(p.id, desde, hasta) { app.repo.historial(p.id, desde, hasta, tic()) }.collectAsState(null)

    BackHandler(guardar || corregir != null) { guardar = false; corregir = null }
    if (guardar) { PantallaExportar(p, hoy) { guardar = false }; return }
    corregir?.let { t ->
        fun hacer(e: Estado) { corregir = null; app.alcance.launch { app.repo.corregir(p.id, t.medicamento.id, t.prevista, e) } }
        Pantalla("Corregir", { corregir = null }) {
            Tarjeta { Text("${t.medicamento.nombre}, ${diaTexto(t.prevista.toLocalDate(), hoy)} a las ${t.prevista.toLocalTime()}", style = Letra.destacado); Text("Ahora pone: ${t.estadoTexto()}", style = Letra.texto) }
            BotonGrande("Sí la tomó", { hacer(Estado.TOMADA) })
            BotonSecundario("No la tomó", { hacer(Estado.OMITIDA) })
            BotonSecundario("No se sabe", { hacer(Estado.PENDIENTE) })
        }
        return
    }
    Pantalla("Historial", onVolver, { CabeceraPersona(p, if (cuidador) "Modo cuidador" else null) }) {
        Opcion("Un día", !semana, { semana = false; atras = 0 })
        Opcion("Una semana", semana, { semana = true; atras = 0 })
        Titulo(if (semana) Informe.periodo(desde, hasta) else diaTexto(desde, hoy).mayuscula())
        val l = tomas
        if (l != null && l.isEmpty()) Text("No hay nada apuntado.", style = Letra.destacado)
        if (semana) for (r in Informe.resumen(l.orEmpty())) Tarjeta(par = if (r.tomadas == r.previstas) colores.bien else colores.tarjeta) {
            Text(r.medicamento.nombre, style = Letra.titulo)
            Text("Tomada ${r.tomadas} de ${r.previstas} veces", style = Letra.destacado)
            if (r.omitidas > 0) Text("No tomada: ${r.omitidas}", style = Letra.texto)
            if (r.sinMarcar > 0) Text("Sin marcar: ${r.sinMarcar}", style = Letra.texto)
        }
        for ((dia, suyas) in l.orEmpty().groupBy { it.prevista.toLocalDate() }.toSortedMap(reverseOrder())) {
            if (semana) Titulo(diaTexto(dia, hoy).mayuscula())
            for (t in suyas) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Tarjeta(par = if (t.estado == Estado.TOMADA) colores.bien else colores.atencion) {
                    Text("${t.prevista.toLocalTime()} · ${t.medicamento.nombre}", style = Letra.destacado)
                    Text(dosisTexto(t.cantidad, t.medicamento.unidad), style = Letra.texto)
                    Text(
                        t.estadoTexto() + (if (t.estado == Estado.TOMADA && t.real != null) " a las ${t.real!!.toLocalTime()}" else "") +
                            (if (t.vecesPospuesta > 0) " · pospuesta ${t.vecesPospuesta} ${if (t.vecesPospuesta == 1) "vez" else "veces"}" else ""),
                        style = Letra.texto,
                    )
                }
                if (cuidador) BotonSecundario("Corregir", { corregir = t })
            }
        }
        BotonSecundario(if (semana) "Semana anterior" else "Día anterior", { atras++ })
        if (atras > 0) BotonSecundario(if (semana) "Semana siguiente" else "Día siguiente", { atras-- })
        if (cuidador) BotonGrande("Guardar para el médico", { guardar = true })
    }
}

@Composable
private fun PantallaExportar(p: Paciente, hoy: LocalDate, onVolver: () -> Unit) {
    val app = app
    val c = LocalContext.current
    val alcance = rememberCoroutineScope()
    var dias by rememberSaveable { mutableLongStateOf(30) }
    var fallo by remember { mutableStateOf(false) }
    fun enviar(pdf: Boolean) = alcance.launch {
        val desde = hoy.minusDays(dias - 1)
        val tomas = app.repo.historialUna(p.id, desde, hoy)
        fallo = runCatching {
            val f = withContext(Dispatchers.IO) {
                val nombre = "Medicinas-${p.nombre.replace(Regex("[^\\p{L}\\p{N}]+"), "-")}-$hoy.${if (pdf) "pdf" else "csv"}"
                // Se vacía antes: no dejamos informes de salud viejos en el teléfono.
                val carpeta = File(app.cacheDir, "compartir").apply { deleteRecursively(); mkdirs() }
                File(carpeta, nombre).also { if (pdf) escribirPdf(it, p, tomas, desde, hoy) else it.writeText(Informe.csv(p, tomas)) }
            }
            compartir(c, f, if (pdf) "application/pdf" else "text/csv")
        }.isFailure
    }
    Pantalla("Guardar para el médico", onVolver) {
        Text("¿De cuánto tiempo?", style = Letra.destacado)
        for ((n, t) in listOf(7L to "Última semana", 30L to "Último mes", 90L to "Últimos tres meses")) Opcion(t, dias == n, { dias = n })
        BotonGrande("Hoja para imprimir o enseñar", { enviar(true) })
        BotonSecundario("Tabla para el ordenador", { enviar(false) })
        if (fallo) Text("No se ha podido crear el archivo.", style = Letra.destacado)
        Text("Contiene datos de salud. Envíelo sólo a quien deba verlo.", style = Letra.texto)
    }
}

private fun compartir(c: Context, f: File, tipo: String) {
    val uri = FileProvider.getUriForFile(c, "${c.packageName}.archivos", f)
    val i = Intent(Intent.ACTION_SEND).setType(tipo).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    i.clipData = android.content.ClipData.newRawUri(null, uri)
    c.startActivity(Intent.createChooser(i, "Guardar o enviar"))
}

/** Resumen por medicina y, después, sólo lo que se salió de lo previsto: lo que interesa en la consulta. */
internal fun escribirPdf(f: File, p: Paciente, tomas: List<Toma>, desde: LocalDate, hasta: LocalDate) {
    val doc = PdfDocument()
    val normal = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f }
    val negrita = Paint(normal).apply { typeface = Typeface.DEFAULT_BOLD }
    val grande = Paint(negrita).apply { textSize = 18f }
    var n = 0
    var pagina: PdfDocument.Page? = null
    var y = 0f
    fun linea(t: String, pincel: Paint, alto: Float = 18f) {
        var resto = t
        do {
            if (pagina == null || y > 790f) {
                pagina?.let(doc::finishPage)
                pagina = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++n).create()); y = 50f
                pagina!!.canvas.drawText("Página $n", 500f, 820f, normal)
            }
            var corte = pincel.breakText(resto, true, 505f, null).coerceAtLeast(1)
            if (corte < resto.length) resto.lastIndexOf(' ', corte).takeIf { it > 0 }?.let { corte = it }
            pagina!!.canvas.drawText(resto.take(corte), 45f, y, pincel)
            y += alto
            resto = resto.drop(corte).trimStart()
        } while (resto.isNotEmpty())
    }
    try {
        linea("Medicinas de ${p.nombre}", grande, 26f)
        linea(Informe.periodo(desde, hasta), normal, 28f)
        for (r in Informe.resumen(tomas)) {
            linea(r.medicamento.nombre + (if (r.medicamento.principioActivo.isBlank()) "" else " (${r.medicamento.principioActivo})"), negrita)
            linea("Tomada ${r.tomadas} de ${r.previstas} veces (${r.porcentaje} %). No tomada: ${r.omitidas}. Sin marcar: ${r.sinMarcar}.", normal, 24f)
        }
        val raras = tomas.filter { it.estado != Estado.TOMADA }
        linea(if (raras.isEmpty()) "No hay tomas sin marcar ni omitidas." else "Tomas omitidas o sin marcar", negrita, 20f)
        val fecha = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
        for (t in raras) linea("${t.prevista.format(fecha)}  ${t.medicamento.nombre}: ${t.estadoTexto().lowercase()}", normal, 16f)
        y += 12f
        linea("Apuntado por la persona o quien la cuida en la aplicación Mis Tomas. «Sin marcar» no significa que no la tomara.", normal)
        pagina?.let(doc::finishPage)
        f.outputStream().use(doc::writeTo)
    } finally { doc.close() }
}
