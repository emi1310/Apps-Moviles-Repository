package com.example.estudia.modelo

import java.time.LocalDate
import java.time.LocalDateTime

// Historial de notificaciones: cada aviso que la app mandó (o quiso mandar,
// aunque las notificaciones estuvieran apagadas) queda guardado para verlo
// después en la pantalla "Notificaciones". Acá está la lógica pura; dónde se
// guarda está en datos/AvisosGuardados.

enum class TipoAviso { EVENTO, TAREA, RESUMEN, RACHA, TEMPORIZADOR, LLEGADA, FINALES, CLASSROOM, OTRO }

data class AvisoRecibido(
    val momento: LocalDateTime,
    val titulo: String,
    val texto: String,
    val tipo: TipoAviso
)

// Cuántos avisos se conservan (los más viejos se descartan).
const val MAXIMO_AVISOS = 150

// Ids de Notificaciones (ver notificaciones/Notificaciones.kt).
private const val ID_RESUMEN_DIARIO = 1
private const val ID_TEMPORIZADOR = 2
private const val ID_RACHA = 4
private const val ID_RESUMEN_SEMANAL = 5
private const val ID_FINALES = 6
private const val ID_LLEGADA = 7
private const val ID_SALIDA = 8
private const val ID_BASE_EVENTOS = 1000
private const val ID_BASE_TAREAS = 500_000
private const val ID_BASE_CLASSROOM = 3_000_000

// El tipo según el id de la notificación; null = no se guarda (el aviso de
// "saliste de la app" mientras estudiás no es algo para revisar después).
fun tipoDeAviso(id: Int): TipoAviso? = when {
    id == ID_SALIDA -> null
    id >= ID_BASE_CLASSROOM -> TipoAviso.CLASSROOM
    id >= ID_BASE_TAREAS -> TipoAviso.TAREA
    id >= ID_BASE_EVENTOS -> TipoAviso.EVENTO
    id == ID_RESUMEN_DIARIO || id == ID_RESUMEN_SEMANAL -> TipoAviso.RESUMEN
    id == ID_RACHA -> TipoAviso.RACHA
    id == ID_TEMPORIZADOR -> TipoAviso.TEMPORIZADOR
    id == ID_FINALES -> TipoAviso.FINALES
    id == ID_LLEGADA -> TipoAviso.LLEGADA
    else -> TipoAviso.OTRO
}

// Suma el aviso adelante (los más nuevos primero). Si es igual al último y
// llegó hace menos de 2 minutos (un aviso repetido), no se duplica.
fun agregarAviso(lista: List<AvisoRecibido>, nuevo: AvisoRecibido, maximo: Int = MAXIMO_AVISOS): List<AvisoRecibido> {
    val ultimo = lista.firstOrNull()
    if (ultimo != null && ultimo.titulo == nuevo.titulo && ultimo.texto == nuevo.texto &&
        !ultimo.momento.plusMinutes(2).isBefore(nuevo.momento)
    ) return lista
    return (listOf(nuevo) + lista).take(maximo)
}

// Cuántos llegaron después de la última vez que abrió la pantalla.
fun avisosSinVer(lista: List<AvisoRecibido>, vistoHasta: LocalDateTime?): Int =
    if (vistoHasta == null) lista.size else lista.count { it.momento.isAfter(vistoHasta) }

// Agrupados por día, del más nuevo al más viejo.
fun avisosPorDia(lista: List<AvisoRecibido>): List<Pair<LocalDate, List<AvisoRecibido>>> =
    lista.sortedByDescending { it.momento }
        .groupBy { it.momento.toLocalDate() }
        .toList()
