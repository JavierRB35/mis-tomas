package es.jrb.mistomas

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import es.jrb.mistomas.data.Deshacer
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.EstadoAgenda
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.ValoresAjustes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/** Un pulso al empezar cada minuto, para que la pantalla cambie sola cuando llega la hora. */
fun tic(): Flow<Unit> = flow { while (true) { emit(Unit); delay(60_000 - System.currentTimeMillis() % 60_000 + 50) } }

data class EstadoInicio(val cargando: Boolean = true, val pacientes: List<Paciente> = emptyList(), val paciente: Paciente? = null, val agenda: EstadoAgenda? = null)

/** Aviso de «hecho» con su botón de deshacer. [cuantas] medicinas, tomadas o no. */
data class Hecho(val deshacer: Deshacer, val cuantas: Int, val nombre: String)

/** Estado que comparten la pantalla de inicio y la de aviso: qué toca, y deshacer lo último. */
@OptIn(ExperimentalCoroutinesApi::class)
class TomaViewModel(aplicacion: Application) : AndroidViewModel(aplicacion) {
    private val app = aplicacion as App
    val ajustes: StateFlow<ValoresAjustes> = app.ajustes.valores.stateIn(viewModelScope, SharingStarted.Eagerly, ValoresAjustes())

    val inicio: StateFlow<EstadoInicio> = combine(app.repo.pacientes, app.ajustes.valores.map { it.pacienteActual }) { l, id ->
        l to (l.find { it.id == id } ?: l.firstOrNull())
    }.flatMapLatest { (l, p) ->
        if (p == null) flowOf(EstadoInicio(false)) else app.repo.agenda(p.id, tic()).map { EstadoInicio(false, l, p, it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), EstadoInicio())

    val sonando = app.repo.sonando(tic()).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _hecho = MutableStateFlow<Hecho?>(null)
    val hecho: StateFlow<Hecho?> = _hecho
    private var caducidad: Job? = null

    fun elegir(p: Long) { cerrarHecho(); viewModelScope.launch { app.ajustes.paciente(p) } }

    fun contestar(p: Paciente, hora: LocalDateTime, meds: Collection<Long>, estado: Estado) {
        // Con el cartel de «hecho» delante no se acepta otra respuesta: un toque repetido no marca la siguiente toma.
        if (_hecho.value != null) return
        // En el alcance de la app: si se cierra la pantalla justo al pulsar, la toma se apunta igual.
        app.alcance.launch {
            val d = app.repo.contestar(p.id, hora, meds, estado) ?: return@launch
            _hecho.value = Hecho(d, d.medicamentos.size, p.nombre)
            caducidad?.cancel()
            caducidad = viewModelScope.launch { delay(SEGUNDOS_DESHACER * 1000L); _hecho.value = null }
        }
    }

    fun posponer(p: Paciente, hora: LocalDateTime, meds: Collection<Long>) {
        app.alcance.launch { app.repo.posponer(p.id, hora, meds, ajustes.value.posponerMin) }
    }

    fun deshacer() {
        val h = _hecho.value ?: return
        cerrarHecho()
        app.alcance.launch { app.repo.deshacer(h.deshacer) }
    }

    fun cerrarHecho() { caducidad?.cancel(); _hecho.value = null }

    companion object { const val SEGUNDOS_DESHACER = 15 }
}
