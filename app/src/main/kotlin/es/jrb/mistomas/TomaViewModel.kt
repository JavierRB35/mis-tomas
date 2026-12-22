package es.jrb.mistomas

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import es.jrb.mistomas.data.Deshacer
import es.jrb.mistomas.data.Estado
import es.jrb.mistomas.data.EstadoAgenda
import es.jrb.mistomas.data.Paciente
import es.jrb.mistomas.data.PorContestar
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
data class Hecho(val deshacer: Deshacer, val cuantas: Int, val paciente: Paciente)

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

    private val reabierta = MutableStateFlow<Pair<Long, LocalDateTime>?>(null)

    /** Lo que enseña la pantalla de aviso: lo que suena, y lo que se acaba de deshacer para poder contestarlo bien. */
    val sonando: StateFlow<List<PorContestar>?> = combine(app.repo.porContestar(tic()), reabierta) { l, r ->
        l.filter { it.suena || (it.paciente.id to it.bloque.hora) == r }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val _hecho = MutableStateFlow<Hecho?>(null)
    val hecho: StateFlow<Hecho?> = _hecho
    private var caducidad: Job? = null
    private var ultimoCambio = 0L

    /** Tras cambiar de toma en pantalla, un segundo toque del mismo temblor no puede contestar la nueva. */
    private fun muySeguido() = SystemClock.elapsedRealtime() - ultimoCambio < 1000

    fun elegir(p: Long) { cerrarHecho(); viewModelScope.launch { app.ajustes.paciente(p) } }

    fun contestar(p: Paciente, hora: LocalDateTime, meds: Collection<Long>, estado: Estado) {
        // Con el cartel de «hecho» delante no se acepta otra respuesta: un toque repetido no marca la siguiente toma.
        if (_hecho.value != null || muySeguido()) return
        reabierta.value = null
        // En el alcance de la app: si se cierra la pantalla justo al pulsar, la toma se apunta igual.
        app.alcance.launch {
            val d = app.repo.contestar(p.id, hora, meds, estado) ?: return@launch
            _hecho.value = Hecho(d, d.medicamentos.size, p)
            caducidad?.cancel()
            caducidad = viewModelScope.launch { delay(SEGUNDOS_DESHACER * 1000L); cerrarHecho() }
        }
    }

    fun posponer(p: Paciente, hora: LocalDateTime, meds: Collection<Long>) {
        if (muySeguido()) return
        ultimoCambio = SystemClock.elapsedRealtime()
        reabierta.value = null
        app.alcance.launch { app.repo.posponer(p.id, hora, meds, ajustes.value.posponerMin) }
    }

    fun deshacer() {
        val h = _hecho.value ?: return
        reabierta.value = h.deshacer.pacienteId to h.deshacer.hora
        app.alcance.launch { app.repo.deshacer(h.deshacer, ajustes.value.posponerMin); cerrarHecho() }
    }

    fun cerrarHecho() { ultimoCambio = SystemClock.elapsedRealtime(); _hecho.value = null; caducidad?.cancel() }

    companion object { const val SEGUNDOS_DESHACER = 15 }
}
