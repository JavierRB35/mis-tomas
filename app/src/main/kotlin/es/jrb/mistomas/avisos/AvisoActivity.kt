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
import es.jrb.mistomas.TomaViewModel
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.pantallas.CabeceraPersona
import es.jrb.mistomas.pantallas.PantallaHecho
import es.jrb.mistomas.pantallas.PantallaToma
import es.jrb.mistomas.pantallas.sentir
import es.jrb.mistomas.ui.TemaMisTomas
import java.time.Duration

/** Pantalla que salta a la hora, también con el teléfono bloqueado. Sólo permite contestar: nada de ajustes. */
class AvisoActivity : ComponentActivity() {
    private val vm: TomaViewModel by viewModels()
    private var preferido by mutableLongStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O_MR1) @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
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
                val turno = lista?.let { l -> l.firstOrNull { it.first.id == preferido } ?: l.firstOrNull() }
                when {
                    h != null -> PantallaHecho(h, { lista?.firstOrNull { it.first.id == h.deshacer.pacienteId }?.let { CabeceraPersona(it.first) } }, vm::deshacer, vm::cerrarHecho)
                    turno != null -> {
                        val (p, b) = turno
                        PantallaToma(
                            b, Duration.between(b.hora, app().repo.ahoraDe(p)).toMinutes() >= 30, ajustes.posponerMin, { CabeceraPersona(p) },
                            onTomar = { sentir(vista, ajustes); vm.contestar(p, b.hora, it, Estado.TOMADA) },
                            onPosponer = { vm.posponer(p, b.hora, it) },
                            onOmitir = { sentir(vista, ajustes); vm.contestar(p, b.hora, it, Estado.OMITIDA) },
                        )
                    }
                    lista != null -> LaunchedEffect(Unit) { finish() }
                }
            }
        }
    }

    private fun app() = application as es.jrb.mistomas.App

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        preferido = intent.getLongExtra(Notificaciones.PACIENTE, 0)
    }
}
