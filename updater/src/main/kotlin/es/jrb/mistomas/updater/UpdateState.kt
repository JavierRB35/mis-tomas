package es.jrb.mistomas.updater

import java.io.File

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val checkedAt: Long) : UpdateState
    data class Available(val info: VersionInfo) : UpdateState

    /** [progress] va de 0 a 1; es null si no se sabe cuánto ocupa la descarga. */
    data class Downloading(val info: VersionInfo, val progress: Float?) : UpdateState

    /** Descargada y comprobada: sólo falta que la persona confirme la instalación. */
    data class Ready(val info: VersionInfo, val file: File) : UpdateState

    /** [message] está listo para enseñarse tal cual. */
    data class Error(val message: String) : UpdateState
}
