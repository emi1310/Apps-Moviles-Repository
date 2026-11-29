package com.example.estudia.datos

import android.content.Context
import com.example.estudia.modelo.AdjuntoClassroom
import com.example.estudia.modelo.CursoClassroom
import com.example.estudia.modelo.PublicacionClassroom
import com.example.estudia.modelo.TipoPublicacion
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime

// Lo que se guarda de Classroom en el teléfono (preferencias de la app): si
// está conectado, qué materia va con cada curso, qué publicaciones ya se
// vieron (para avisar solo lo nuevo) y las últimas, para mostrarlas.
data class EstadoClassroom(
    val conectado: Boolean = false,
    val crearTareas: Boolean = true,
    val cursos: List<CursoClassroom> = emptyList(),
    // id del curso -> id de la materia (CURSO_IGNORADO = no seguirlo).
    val vinculos: Map<String, Int> = emptyMap(),
    val vistas: Set<String> = emptySet(),
    // Las tareas de Classroom que ya se cargaron en la app (una vez cada una).
    val importadas: Set<String> = emptySet(),
    // Los archivos de Drive ya guardados en una materia (por su id).
    val guardados: Set<String> = emptySet(),
    val recientes: List<PublicacionClassroom> = emptyList(),
    val ultimaRevision: LocalDateTime? = null,
    // Hay que volver a dar el permiso (se venció o se quitó desde Google).
    val sinPermiso: Boolean = false
)

object ClassroomGuardado {

    private const val ARCHIVO = "classroom"
    private const val MAXIMO_VISTAS = 1500

    private val estado = MutableStateFlow<EstadoClassroom?>(null)

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    @Synchronized
    fun actual(context: Context): EstadoClassroom {
        estado.value?.let { return it }
        val p = prefs(context)
        val leido = EstadoClassroom(
            conectado = p.getBoolean("conectado", false),
            crearTareas = p.getBoolean("crear_tareas", true),
            cursos = runCatching { leerCursos(p.getString("cursos", null)) }.getOrDefault(emptyList()),
            vinculos = runCatching { leerVinculos(p.getString("vinculos", null)) }.getOrDefault(emptyMap()),
            vistas = p.getStringSet("vistas", emptySet()).orEmpty().toSet(),
            importadas = p.getStringSet("importadas", emptySet()).orEmpty().toSet(),
            guardados = p.getStringSet("guardados", emptySet()).orEmpty().toSet(),
            recientes = runCatching { leerPublicaciones(p.getString("recientes", null)) }.getOrDefault(emptyList()),
            ultimaRevision = p.getString("ultima", null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
            sinPermiso = p.getBoolean("sin_permiso", false)
        )
        estado.value = leido
        return leido
    }

    fun flujo(context: Context): StateFlow<EstadoClassroom?> {
        actual(context)
        return estado
    }

    @Synchronized
    fun cambiar(context: Context, cambio: (EstadoClassroom) -> EstadoClassroom) {
        val nuevo = cambio(actual(context)).let { it.copy(vistas = it.vistas.toList().takeLast(MAXIMO_VISTAS).toSet()) }
        prefs(context).edit()
            .putBoolean("conectado", nuevo.conectado)
            .putBoolean("crear_tareas", nuevo.crearTareas)
            .putString("cursos", escribirCursos(nuevo.cursos))
            .putString("vinculos", JSONObject(nuevo.vinculos as Map<*, *>).toString())
            .putStringSet("vistas", nuevo.vistas)
            .putStringSet("importadas", nuevo.importadas.toList().takeLast(MAXIMO_VISTAS).toSet())
            .putStringSet("guardados", nuevo.guardados)
            .putString("recientes", escribirPublicaciones(nuevo.recientes))
            .putString("ultima", nuevo.ultimaRevision?.toString())
            .putBoolean("sin_permiso", nuevo.sinPermiso)
            .apply()
        estado.value = nuevo
    }

    // Al desconectar se olvida todo (las tareas ya creadas quedan en la app).
    @Synchronized
    fun borrar(context: Context) {
        prefs(context).edit().clear().apply()
        estado.value = EstadoClassroom()
    }

    private fun escribirCursos(cursos: List<CursoClassroom>) = JSONArray().apply {
        cursos.forEach { put(JSONObject().put("id", it.id).put("n", it.nombre).put("s", it.seccion ?: "")) }
    }.toString()

    private fun leerCursos(json: String?): List<CursoClassroom> {
        if (json.isNullOrBlank()) return emptyList()
        val a = JSONArray(json)
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            CursoClassroom(o.getString("id"), o.optString("n"), o.optString("s").ifEmpty { null })
        }
    }

    private fun leerVinculos(json: String?): Map<String, Int> {
        if (json.isNullOrBlank()) return emptyMap()
        val o = JSONObject(json)
        return o.keys().asSequence().associateWith { o.getInt(it) }
    }

    private fun escribirPublicaciones(lista: List<PublicacionClassroom>) = JSONArray().apply {
        lista.forEach { p ->
            put(
                JSONObject()
                    .put("id", p.id).put("c", p.cursoId).put("k", p.tipo.name)
                    .put("t", p.titulo).put("x", p.texto.take(600))
                    .put("e", p.entrega?.toString() ?: "")
                    .put("l", p.link ?: "")
                    .put("u", p.actualizada.toString())
                    .put("a", JSONArray().apply { p.adjuntos.forEach { put(JSONObject().put("t", it.titulo).put("u", it.url).put("d", it.driveId ?: "")) } })
            )
        }
    }.toString()

    private fun leerPublicaciones(json: String?): List<PublicacionClassroom> {
        if (json.isNullOrBlank()) return emptyList()
        val a = JSONArray(json)
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val adjuntos = o.optJSONArray("a")
            PublicacionClassroom(
                id = o.getString("id"),
                cursoId = o.optString("c"),
                tipo = runCatching { TipoPublicacion.valueOf(o.optString("k")) }.getOrDefault(TipoPublicacion.AVISO),
                titulo = o.optString("t"),
                texto = o.optString("x"),
                entrega = o.optString("e").ifEmpty { null }?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
                link = o.optString("l").ifEmpty { null },
                adjuntos = if (adjuntos == null) emptyList() else (0 until adjuntos.length()).mapNotNull { j ->
                    adjuntos.optJSONObject(j)?.let { AdjuntoClassroom(it.optString("t"), it.optString("u"), it.optString("d").ifEmpty { null }) }
                },
                actualizada = runCatching { LocalDateTime.parse(o.optString("u")) }.getOrElse { LocalDateTime.now() }
            )
        }
    }
}
