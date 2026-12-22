package es.jrb.mistomas.avisos

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.lifecycleScope
import es.jrb.mistomas.TomaViewModel
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.pantallas.CabeceraPersona
import es.jrb.mistomas.pantallas.PantallaHecho
import es.jrb.mistomas.pantallas.PantallaToma
import es.jrb.mistomas.pantallas.sentir
import es.jrb.mistomas.ui.TemaMisTomas
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Pantalla que salta a la hora, también con el teléfono bloqueado. Sólo permite contestar: nada de ajustes. */
class AvisoActivity : ComponentActivity() {
    private val vm: TomaViewModel by viewModels()
    private var apagado: Job? = null
    private var preferido by mutableLongStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        mantenerEncendida()
        preferido = intent.getLongExtra(Notificaciones.PACIENTE, 0)
        setContent {
            TemaMisTomas {
                val sonando by vm.sonando.collectAsState()
                val hecho by vm.hecho.collectAsState()
                val ajustes by vm.ajustes.collectAsState()
                val vista = LocalView.current
                val h = hecho
                val lista = sonando
                // Si coinciden dos personas, primero la del aviso y luego la otra, cada una con su nombre y color.
                val turno = lista?.let { l -> l.firstOrNull { it.paciente.id == preferido } ?: l.firstOrNull() }
                when {
                    h != null -> PantallaHecho(h, { CabeceraPersona(h.paciente) }, vm::deshacer, vm::cerrarHecho)
                    turno != null -> {
                        val (p, b) = turno
                        PantallaToma(
                            p.id, b, app().repo.ahoraDe(p), ajustes.posponerMin, { CabeceraPersona(p) },
                            onTomar = { sentir(vista, ajustes); vm.contestar(p, b.hora, it, Estado.TOMADA) },
                            onPosponer = { vm.posponer(p, b.hora, it) },
                            onOmitir = { sentir(vista, ajustes); vm.contestar(p, b.hora, it, Estado.OMITIDA) },
                        )
                    }
                    // La lista llega de la base un instante después que «hecho» o «deshacer»: sin esta espera, deshacer cerraba el aviso.
                    lista != null -> LaunchedEffect(Unit) { delay(700); finish() }
                }
            }
        }
    }

    /** Dos minutos y se apaga: si nadie la ve de noche, no debe agotar la batería. Cada repetición la vuelve a encender. */
    private fun mantenerEncendida() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        apagado?.cancel()
        apagado = lifecycleScope.launch { delay(120_000); window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    private fun app() = application as es.jrb.mistomas.App

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        mantenerEncendida()
        preferido = intent.getLongExtra(Notificaciones.PACIENTE, 0)
    }
}
