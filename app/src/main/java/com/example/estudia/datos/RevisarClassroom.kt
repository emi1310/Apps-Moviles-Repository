package com.example.estudia.datos

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.estudia.EstudiaApp
import com.example.estudia.R
import com.example.estudia.modelo.CURSO_IGNORADO
import com.example.estudia.modelo.PublicacionClassroom
import com.example.estudia.modelo.TipoPublicacion
import com.example.estudia.modelo.juntarRecientes
import com.example.estudia.modelo.materiaDelCurso
import com.example.estudia.modelo.novedadesClassroom
import com.example.estudia.modelo.tareaDeClassroom
import com.example.estudia.notificaciones.Notificaciones
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

data class ResultadoClassroom(val novedades: Int = 0, val tareasCreadas: Int = 0, val sinPermiso: Boolean = false, val error: Boolean = false)

// Revisa Classroom: trae los cursos y lo último de cada uno, avisa lo nuevo
// (tareas, avisos del profe y materiales) y, si está activado, crea en la
// materia vinculada las tareas con fecha de entrega. La primera vez no avisa
// (sería todo "nuevo"): solo crea las tareas que todavía no vencieron.
object RevisarClassroom {

    private val cerrojo = Mutex()

    suspend fun revisar(context: Context): ResultadoClassroom = cerrojo.withLock {
        val app = context.applicationContext as EstudiaApp
        val antes = ClassroomGuardado.actual(app)
        if (!antes.conectado) return ResultadoClassroom()
        val token = withContext(Dispatchers.IO) { ClienteClassroom.tokenSinPreguntar(app) }
        if (token == null) {
            ClassroomGuardado.cambiar(app) { it.copy(sinPermiso = true) }
            return ResultadoClassroom(sinPermiso = true)
        }
        val leido = withContext(Dispatchers.IO) {
            runCatching {
                val cursos = ClienteClassroom.cursos(token)
                val publicaciones = cursos
                    .filter { antes.vinculos[it.id] != CURSO_IGNORADO }
                    .flatMap { curso -> runCatching { ClienteClassroom.publicaciones(token, curso.id) }.getOrDefault(emptyList()) }
                cursos to publicaciones
            }
        }
        val (cursos, publicaciones) = leido.getOrElse { e ->
            val sinPermiso = e is ClienteClassroom.ErrorClassroom && (e.codigo == 401 || e.codigo == 403)
            if (sinPermiso) ClassroomGuardado.cambiar(app) { it.copy(sinPermiso = true) }
            return ResultadoClassroom(sinPermiso = sinPermiso, error = !sinPermiso)
        }

        val primeraVez = antes.ultimaRevision == null
        val nuevas = novedadesClassroom(publicaciones, antes.vistas)
        val usuario = app.repositorio.usuarioActual.first()
        val materias = usuario?.materias.orEmpty()
        val hoy = LocalDate.now()

        // Tareas con fecha: a la materia vinculada (con aviso el día anterior).
        // Se miran todas las que todavía no se importaron (no solo las nuevas):
        // así, si un curso recién ahora tiene materia, se traen sus tareas.
        // Cada una se importa una sola vez (si la borrás, no vuelve).
        var creadas = 0
        val importadas = mutableSetOf<String>()
        if (antes.crearTareas && usuario != null) {
            publicaciones.filter { it.tipo == TipoPublicacion.TAREA && it.id !in antes.importadas }.forEach { p ->
                val curso = cursos.firstOrNull { it.id == p.cursoId } ?: return@forEach
                val materia = materiaDelCurso(curso, antes.vinculos, materias) ?: return@forEach
                val (titulo, fecha) = tareaDeClassroom(p, materia, hoy) ?: run {
                    // Ya estaba cargada, venció o es vieja: no hace falta volver a mirarla.
                    importadas += p.id
                    return@forEach
                }
                runCatching {
                    val tarea = app.repositorio.agregarTarea(materia.id, titulo, fecha, avisoDiasAntes = if (fecha != null) 1 else null)
                    app.avisos.programarTarea(tarea)
                    importadas += p.id
                    creadas++
                }
            }
        }

        if (!primeraVez && nuevas.isNotEmpty()) {
            avisar(app, nuevas.sortedBy { it.actualizada }, cursos.associate { c ->
                c.id to (materiaDelCurso(c, antes.vinculos, materias)?.nombre ?: c.nombre)
            })
        }

        ClassroomGuardado.cambiar(app) {
            it.copy(
                cursos = cursos,
                vistas = it.vistas + publicaciones.map { p -> p.id },
                importadas = it.importadas + importadas,
                recientes = juntarRecientes(publicaciones, it.recientes.filter { r -> cursos.any { c -> c.id == r.cursoId } }),
                ultimaRevision = LocalDateTime.now(),
                sinPermiso = false
            )
        }
        ResultadoClassroom(novedades = if (primeraVez) 0 else nuevas.size, tareasCreadas = creadas)
    }

    // Una notificación por novedad; si son muchas, una sola con la lista.
    private fun avisar(context: Context, nuevas: List<PublicacionClassroom>, nombres: Map<String, String>) {
        val lineas = nuevas.map { linea(context, it) }
        if (nuevas.size > 4) {
            Notificaciones.mostrar(
                context, Notificaciones.ID_BASE_CLASSROOM,
                context.getString(R.string.classroom_notif_varias, nuevas.size),
                nuevas.zip(lineas).joinToString("\n") { (p, l) -> "${nombres[p.cursoId].orEmpty()}: $l" }
            )
            return
        }
        nuevas.zip(lineas).forEach { (p, l) ->
            Notificaciones.mostrar(
                context, Notificaciones.ID_BASE_CLASSROOM + 1 + (p.id.hashCode() and 0x7FFFFFFF) % 900_000,
                context.getString(R.string.classroom_notif_titulo, nombres[p.cursoId].orEmpty()),
                l
            )
        }
    }

    private fun linea(context: Context, p: PublicacionClassroom): String = when (p.tipo) {
        TipoPublicacion.TAREA -> {
            val entrega = p.entrega?.format(DateTimeFormatter.ofPattern("dd/MM HH:mm"))
            if (entrega == null) context.getString(R.string.classroom_notif_tarea, p.titulo)
            else context.getString(R.string.classroom_notif_tarea_fecha, p.titulo, entrega)
        }
        TipoPublicacion.AVISO -> context.getString(R.string.classroom_notif_aviso, p.titulo)
        TipoPublicacion.MATERIAL -> context.getString(R.string.classroom_notif_material, p.titulo)
    }
}

// Cada una hora, con internet, revisa Classroom (aunque la app esté cerrada).
class ClassroomWorker(context: Context, parametros: WorkerParameters) : CoroutineWorker(context, parametros) {

    override suspend fun doWork(): Result {
        val resultado = RevisarClassroom.revisar(applicationContext)
        return if (resultado.error) Result.retry() else Result.success()
    }

    companion object {
        private const val TRABAJO = "revisar_classroom"

        fun programar(context: Context, activa: Boolean) {
            val workManager = WorkManager.getInstance(context.applicationContext)
            if (!activa) {
                workManager.cancelUniqueWork(TRABAJO)
                return
            }
            val cadaHora = PeriodicWorkRequestBuilder<ClassroomWorker>(1, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            workManager.enqueueUniquePeriodicWork(TRABAJO, ExistingPeriodicWorkPolicy.KEEP, cadaHora)
        }
    }
}
