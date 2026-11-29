package com.example.estudia.modelo

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

// Integración con Google Classroom (solo lectura): los cursos del estudiante
// y lo que se publica en cada uno (tareas, avisos del profe y materiales).
// Acá está la lógica pura; la conexión está en datos/ClienteClassroom y la
// revisión periódica en datos/RevisarClassroom.

data class CursoClassroom(val id: String, val nombre: String, val seccion: String? = null)

enum class TipoPublicacion { TAREA, AVISO, MATERIAL }

// driveId: el archivo de Drive (para poder guardarlo en la materia); null = link, video o formulario.
data class AdjuntoClassroom(val titulo: String, val url: String, val driveId: String? = null)

data class PublicacionClassroom(
    val id: String,
    val cursoId: String,
    val tipo: TipoPublicacion,
    val titulo: String,
    val texto: String,
    // Solo las tareas: cuándo se entrega (en la hora del teléfono).
    val entrega: LocalDateTime? = null,
    // El link para abrirla en Classroom.
    val link: String? = null,
    val adjuntos: List<AdjuntoClassroom> = emptyList(),
    val actualizada: LocalDateTime
)

// Vínculo de un curso que no se sigue (no avisa ni crea tareas).
const val CURSO_IGNORADO = -1

// Cuántas publicaciones recientes se guardan para mostrar en la pantalla.
const val MAXIMO_RECIENTES_CLASSROOM = 40

// Classroom da la fecha y hora de entrega en UTC; acá se pasa a la hora del
// teléfono. Sin hora, se toma el final de ese día.
fun fechaEntregaClassroom(anio: Int?, mes: Int?, dia: Int?, hora: Int?, minutos: Int?, zona: ZoneId = ZoneId.systemDefault()): LocalDateTime? {
    if (anio == null || mes == null || dia == null) return null
    val fecha = runCatching { LocalDate.of(anio, mes, dia) }.getOrNull() ?: return null
    if (hora == null) return fecha.atTime(23, 59)
    val utc = fecha.atTime(LocalTime.of(hora.coerceIn(0, 23), (minutos ?: 0).coerceIn(0, 59)))
    return utc.atOffset(ZoneOffset.UTC).atZoneSameInstant(zona).toLocalDateTime()
}

// La materia de la app que corresponde al curso: la que eligió el estudiante
// o, si no eligió, la de nombre parecido. null = sin materia (o ignorado).
fun materiaDelCurso(curso: CursoClassroom, vinculos: Map<String, Int>, materias: List<Materia>): Materia? {
    val elegida = vinculos[curso.id]
    if (elegida == CURSO_IGNORADO) return null
    if (elegida != null) return materias.firstOrNull { it.id == elegida }
    return materiaParaCurso(curso.nombre, materias.filter { !it.archivada })
}

// Los cursos de Classroom suelen tener prefijos o plurales distintos
// ("TS DESOFT Prácticas Profesionalizantes II" para "Práctica
// Profesionalizante II"). Primero se prueba el parecido común; si no, la
// materia cuyas palabras (sin tildes ni plural) están todas en el nombre del
// curso, la de más palabras si hay varias.
fun materiaParaCurso(nombreCurso: String, materias: List<Materia>): Materia? {
    materiaParecida(nombreCurso, materias)?.let { return it }
    val delCurso = palabrasDelNombre(nombreCurso)
    return materias
        .map { it to palabrasDelNombre(it.nombre) }
        .filter { (_, palabras) -> palabras.isNotEmpty() && palabras.all { it in delCurso } }
        .maxByOrNull { (_, palabras) -> palabras.size }
        ?.first
}

private fun palabrasDelNombre(texto: String): Set<String> =
    normalizarNombre(texto).split(Regex("""[^a-z0-9]+"""))
        .filter { it.isNotEmpty() }
        .map { if (it.length > 3 && it.endsWith("s")) it.dropLast(1) else it }
        // La raíz: "orientada" y "orientado", "probabilidad" y "probabilidades".
        .map { if (it.length > 6) it.take(6) else it }
        .filter { it !in setOf("de", "del", "la", "las", "el", "los", "y", "e", "a", "en") }
        .toSet()

// En qué carpeta de la materia va un adjunto, según de dónde viene.
fun categoriaDeAdjunto(tipo: TipoPublicacion): CategoriaArchivo = when (tipo) {
    TipoPublicacion.TAREA -> CategoriaArchivo.TPS
    TipoPublicacion.MATERIAL -> CategoriaArchivo.TEORIA
    TipoPublicacion.AVISO -> CategoriaArchivo.INFORMACION
}

// Los documentos de Google (Docs, Presentaciones, Hojas, Dibujos) no se
// descargan tal cual: se exportan a PDF. null = se descarga el archivo como está.
fun exportacionDeDrive(tipoMime: String): String? = when {
    tipoMime == "application/vnd.google-apps.document" ||
        tipoMime == "application/vnd.google-apps.presentation" ||
        tipoMime == "application/vnd.google-apps.spreadsheet" ||
        tipoMime == "application/vnd.google-apps.drawing" -> "application/pdf"
    else -> null
}

// El nombre con el que se guarda: si se exportó a PDF, con ".pdf" al final.
fun nombreDescargado(nombre: String, exportadoAPdf: Boolean): String {
    val limpio = nombre.trim().ifEmpty { "archivo" }
    return if (exportadoAPdf && !limpio.lowercase().endsWith(".pdf")) "$limpio.pdf" else limpio
}

// Lo que todavía no se había visto.
fun novedadesClassroom(publicaciones: List<PublicacionClassroom>, vistas: Set<String>): List<PublicacionClassroom> =
    publicaciones.filter { it.id !in vistas }

// Si de esta publicación hay que crear una tarea en la app: tareas con fecha
// de entrega que todavía no pasó y que no estén ya cargadas (mismo título).
// Las tareas sin fecha de entrega también se traen (sin fecha), si se
// publicaron hace poco: muchos profes no ponen fecha.
const val DIAS_TAREA_SIN_FECHA = 21L

fun tareaDeClassroom(publicacion: PublicacionClassroom, materia: Materia, hoy: LocalDate): Pair<String, LocalDate?>? {
    if (publicacion.tipo != TipoPublicacion.TAREA) return null
    val fecha = publicacion.entrega?.toLocalDate()
    if (fecha != null && fecha.isBefore(hoy)) return null
    if (fecha == null && publicacion.actualizada.toLocalDate().isBefore(hoy.minusDays(DIAS_TAREA_SIN_FECHA))) return null
    val titulo = publicacion.titulo.trim().take(120)
    if (titulo.isEmpty()) return null
    val yaEsta = materia.tareas.any { normalizarNombre(it.titulo) == normalizarNombre(titulo) }
    return if (yaEsta) null else titulo to fecha
}

// Las más nuevas primero, sin repetidas, con tope.
fun juntarRecientes(nuevas: List<PublicacionClassroom>, anteriores: List<PublicacionClassroom>): List<PublicacionClassroom> =
    (nuevas + anteriores).distinctBy { it.id }.sortedByDescending { it.actualizada }.take(MAXIMO_RECIENTES_CLASSROOM)
