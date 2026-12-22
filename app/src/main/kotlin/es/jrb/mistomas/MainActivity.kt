package es.jrb.mistomas

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.Surface
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import es.jrb.mistomas.pantallas.*
import es.jrb.mistomas.ui.TemaMisTomas
import es.jrb.mistomas.ui.colores
import kotlinx.coroutines.launch
import java.time.ZoneId

class MainActivity : ComponentActivity() {
    private val vm: TomaViewModel by viewModels()
    private var abrir by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) abrir = intent.getStringExtra("abrir")
        setContent { TemaMisTomas { MisTomas(vm, abrir) { abrir = null } } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); abrir = intent.getStringExtra("abrir") }
}

private const val CIERRE_CUIDADOR_MS = 5 * 60_000L

@Composable
fun MisTomas(vm: TomaViewModel, abrir: String?, onAbierto: () -> Unit) {
    val app = app
    val e by vm.inicio.collectAsState()
    val ajustes by vm.ajustes.collectAsState()
    val nav = rememberNavController()
    val alcance = rememberCoroutineScope()
    val p = e.paciente
    // Un toque doble no debe abrir dos veces lo mismo.
    fun ir(ruta: String) = nav.navigate(ruta) { launchSingleTop = true }
    fun volver() { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    fun inicio() { nav.popBackStack("inicio", false) }

    if (e.cargando) { Surface(Modifier.fillMaxSize(), color = colores.pantalla.fondo) {}; return }
    if (p == null) {
        // Primera vez: una persona, y directamente su primera medicina.
        LaunchedEffect(Unit) { app.ajustes.zonaCasa(ZoneId.systemDefault().id) }
        PantallaPersona(0, primera = true, onHecho = { id -> vm.elegir(id) }, onVolver = null)
        return
    }
    PedirAvisos()
    CerrarCuidador(nav, ::inicio)
    LaunchedEffect(abrir) { if (abrir == "actualizacion") { inicio(); ir("actualizacion") }; if (abrir != null) onAbierto() }

    NavHost(nav, "inicio") {
        composable("inicio") {
            PantallaInicio(vm, e, { ir("selector") }, { ir("yalatome") }, { ir("fiabilidad") }) { ir(if (ajustes.pin == null) "cuidador" else "pedirpin") }
        }
        composable("yalatome") { PantallaYaLaTome(e, ::volver) { ir("historial/ver") } }
        composable("selector") { PantallaSelector(e.pacientes, p.id, { vm.elegir(it.id); volver() }, ::volver) }
        composable("pedirpin") {
            val pin = ajustes.pin
            fun entrar() = nav.navigate("cuidador") { popUpTo("inicio") }
            if (pin != null) PantallaPedirPin(pin, ::entrar, ::volver)
        }
        composable("cuidador") { PantallaCuidador(p, ::ir, ::inicio) }
        composable("medicina/{id}") { b -> val id = b.arguments!!.getString("id")!!.toLong(); PantallaMedicina(p, id, { ir("editar/$id") }, ::volver) }
        composable("editar/{id}") { b -> PantallaEditar(p, b.arguments!!.getString("id")!!.toLong(), ::volver, ::volver) }
        composable("historial/{modo}") { b -> PantallaHistorial(p, b.arguments!!.getString("modo") == "cuidador", ::volver) }
        composable("personas") { PantallaPersonas(e.pacientes, ::ir, ::volver) }
        composable("persona/{id}") { b ->
            val id = b.arguments!!.getString("id")!!.toLong()
            PantallaPersona(id, false, { nuevo -> if (id == 0L) alcance.launch { app.ajustes.paciente(nuevo) }; volver() }, ::volver)
        }
        composable("viaje") { PantallaViaje(p, ::volver) }
        composable("fiabilidad") { PantallaFiabilidad(::volver) }
        composable("copia") { PantallaCopia(::volver) }
        composable("ajustes") { PantallaAjustes(::ir, ::volver) }
        composable("pin") { PantallaPin(::volver) }
        composable("actualizacion") { PantallaActualizacion(::volver) }
    }
}

/** El permiso de avisos se pide una vez al empezar: sin él la app no sirve para nada. */
@Composable
private fun PedirAvisos() {
    var pedido by rememberSaveable { mutableStateOf(false) }
    val permiso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (!pedido && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { pedido = true; permiso.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
}

/** Si el cuidador se deja el modo abierto, al volver al cabo de un rato aparece la pantalla de la persona. */
@Composable
private fun CerrarCuidador(nav: NavHostController, inicio: () -> Unit) {
    var salida by rememberSaveable { mutableLongStateOf(0L) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { salida = SystemClock.elapsedRealtime() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        val fuera = SystemClock.elapsedRealtime() - salida // Negativo: el teléfono se ha reiniciado entretanto.
        if (salida != 0L && (fuera < 0 || fuera > CIERRE_CUIDADOR_MS) &&
            // «cuidador» está debajo de todas sus pantallas: si sigue en la pila, el modo está abierto.
            runCatching { nav.getBackStackEntry("cuidador") }.isSuccess) inicio()
    }
}
