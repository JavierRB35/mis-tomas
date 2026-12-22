package es.jrb.mistomas.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

private val Context.almacen by preferencesDataStore("ajustes")

data class ValoresAjustes(
    val pacienteActual: Long = 0,
    val posponerMin: Int = 10,
    val repetirMin: Int = 10,
    val repeticiones: Int = 3,
    val sonidoAlConfirmar: Boolean = true,
    val vibrarAlConfirmar: Boolean = true,
    val pin: String? = null,
    /** Zona de casa, para poder «seguir con la hora de casa» aunque se decida ya de viaje. */
    val zonaCasa: String? = null,
)

class Ajustes(private val context: Context) {
    val valores: Flow<ValoresAjustes> = context.almacen.data.map { p ->
        val d = ValoresAjustes()
        ValoresAjustes(
            p[PACIENTE] ?: d.pacienteActual, p[POSPONER] ?: d.posponerMin, p[REPETIR] ?: d.repetirMin, p[VECES] ?: d.repeticiones,
            p[SONIDO] ?: d.sonidoAlConfirmar, p[VIBRAR] ?: d.vibrarAlConfirmar, p[PIN], p[CASA],
        )
    }

    suspend fun leer(): ValoresAjustes = valores.first()
    suspend fun paciente(id: Long) = poner(PACIENTE, id)
    suspend fun posponer(min: Int) = poner(POSPONER, min)
    suspend fun repetir(min: Int) = poner(REPETIR, min)
    suspend fun repeticiones(n: Int) = poner(VECES, n)
    suspend fun sonido(si: Boolean) = poner(SONIDO, si)
    suspend fun zonaCasa(zona: String) = poner(CASA, zona)
    suspend fun vibrar(si: Boolean) = poner(VIBRAR, si)

    /** El PIN evita cambios por despiste; no es una protección fuerte (cuatro cifras). */
    suspend fun ponerPin(pin: String?) {
        context.almacen.edit { p -> if (pin == null) p.remove(PIN) else p[PIN] = resumir(pin, nuevaSal()) }
    }

    private suspend fun <T> poner(k: Preferences.Key<T>, v: T) { context.almacen.edit { it[k] = v } }

    companion object {
        private val PACIENTE = longPreferencesKey("paciente")
        private val POSPONER = intPreferencesKey("posponer")
        private val REPETIR = intPreferencesKey("repetir")
        private val VECES = intPreferencesKey("repeticiones")
        private val SONIDO = booleanPreferencesKey("sonido")
        private val VIBRAR = booleanPreferencesKey("vibrar")
        private val CASA = stringPreferencesKey("zona_casa")
        private val PIN = stringPreferencesKey("pin")

        private fun nuevaSal() = ByteArray(16).also { SecureRandom().nextBytes(it) }
        private fun resumir(pin: String, sal: ByteArray): String {
            val b = Base64.getEncoder()
            return b.encodeToString(sal) + ":" + b.encodeToString(MessageDigest.getInstance("SHA-256").digest(sal + pin.toByteArray()))
        }

        fun pinCorrecto(guardado: String, pin: String): Boolean =
            resumir(pin, Base64.getDecoder().decode(guardado.substringBefore(':'))) == guardado
    }
}
