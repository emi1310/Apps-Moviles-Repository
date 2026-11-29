package com.example.estudia.datos

import android.content.Context
import com.example.estudia.modelo.AdjuntoClassroom
import com.example.estudia.modelo.CursoClassroom
import com.example.estudia.modelo.PublicacionClassroom
import com.example.estudia.modelo.TipoPublicacion
import com.example.estudia.modelo.fechaEntregaClassroom
import com.example.estudia.modelo.exportacionDeDrive
import com.example.estudia.modelo.nombreDescargado
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Tasks
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

// Conexión con la API de Google Classroom, solo lectura. El permiso lo da el
// estudiante con su cuenta de Google (AuthorizationClient de Google Play
// Services): Google reconoce la app por el paquete y la huella de la firma,
// registrados en Google Cloud, así que no hay ninguna clave en la app.
// Los pedidos son HTTP comunes, como los de Gemini.
object ClienteClassroom {

    private const val BASE = "https://classroom.googleapis.com/v1"

    val ALCANCES = listOf(
        "https://www.googleapis.com/auth/classroom.courses.readonly",
        "https://www.googleapis.com/auth/classroom.coursework.me.readonly",
        "https://www.googleapis.com/auth/classroom.announcements.readonly",
        "https://www.googleapis.com/auth/classroom.courseworkmaterials.readonly"
    )

    fun pedido(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes(ALCANCES.map { Scope(it) }).build()

    // Para guardar un adjunto en la materia hace falta, además, leer ese
    // archivo de Drive. Se pide recién cuando se toca "Guardar en la materia".
    private const val ALCANCE_DRIVE = "https://www.googleapis.com/auth/drive.readonly"

    fun pedidoConDrive(): AuthorizationRequest =
        AuthorizationRequest.builder().setRequestedScopes((ALCANCES + ALCANCE_DRIVE).map { Scope(it) }).build()

    // Lo bajado de Drive, en un archivo temporal.
    class Descarga(val nombre: String, val tipoMime: String, val archivo: java.io.File)

    // Baja un archivo de Drive (los documentos de Google, exportados a PDF).
    // Tope: 50 MB. No se puede llamar desde el hilo principal.
    fun descargar(token: String, driveId: String, carpetaTemporal: java.io.File): Descarga {
        val id = URLEncoder.encode(driveId, "UTF-8")
        val datos = obtener(token, "https://www.googleapis.com/drive/v3/files/$id?fields=name,mimeType,size&supportsAllDrives=true")
        val mime = datos.optString("mimeType")
        val exportar = exportacionDeDrive(mime)
        if (exportar == null && mime.startsWith("application/vnd.google-apps.")) throw ErrorClassroom(415)
        if (datos.optString("size").toLongOrNull()?.let { it > TOPE_DESCARGA } == true) throw ErrorClassroom(413)
        val url = if (exportar != null) "https://www.googleapis.com/drive/v3/files/$id/export?mimeType=${URLEncoder.encode(exportar, "UTF-8")}"
        else "https://www.googleapis.com/drive/v3/files/$id?alt=media&supportsAllDrives=true"
        carpetaTemporal.mkdirs()
        val destino = java.io.File.createTempFile("drive_", ".tmp", carpetaTemporal)
        val conexion = URL(url).openConnection() as HttpURLConnection
        try {
            conexion.connectTimeout = 15_000
            conexion.readTimeout = 60_000
            conexion.setRequestProperty("Authorization", "Bearer $token")
            val codigo = conexion.responseCode
            if (codigo != HttpURLConnection.HTTP_OK) throw ErrorClassroom(codigo)
            conexion.inputStream.use { entrada ->
                destino.outputStream().use { salida ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val leidos = entrada.read(buffer)
                        if (leidos < 0) break
                        total += leidos
                        if (total > TOPE_DESCARGA) throw ErrorClassroom(413)
                        salida.write(buffer, 0, leidos)
                    }
                }
            }
        } catch (e: Exception) {
            destino.delete()
            throw e
        } finally {
            conexion.disconnect()
        }
        return Descarga(nombreDescargado(datos.optString("name"), exportar != null), exportar ?: mime.ifEmpty { "application/octet-stream" }, destino)
    }

    private const val TOPE_DESCARGA = 50L * 1024 * 1024

    // El token para leer, sin mostrar nada (para la revisión en segundo plano).
    // null = hay que volver a dar el permiso desde la pantalla de Classroom.
    // No se puede llamar desde el hilo principal.
    fun tokenSinPreguntar(context: Context): String? = runCatching {
        val resultado = Tasks.await(Identity.getAuthorizationClient(context.applicationContext).authorize(pedido()), 30, TimeUnit.SECONDS)
        if (resultado.hasResolution()) null else resultado.accessToken
    }.getOrNull()

    // Error de un pedido: 401/403 = sin permiso; otro = falla de red o del servidor.
    class ErrorClassroom(val codigo: Int) : Exception("Classroom respondió $codigo")

    fun cursos(token: String): List<CursoClassroom> =
        paginas(token, "$BASE/courses?studentId=me&courseStates=ACTIVE&pageSize=50", "courses").mapNotNull { c ->
            val id = c.optString("id").ifEmpty { return@mapNotNull null }
            CursoClassroom(id, c.optString("name").trim(), c.optString("section").trim().ifEmpty { null })
        }

    // Lo último de un curso: tareas, avisos y materiales (lo más nuevo primero).
    // Si un tipo falla (por ejemplo, el profe desactivó algo), se siguen los demás.
    fun publicaciones(token: String, cursoId: String): List<PublicacionClassroom> {
        val curso = URLEncoder.encode(cursoId, "UTF-8")
        val tareas = runCatching {
            obtener(token, "$BASE/courses/$curso/courseWork?orderBy=updateTime%20desc&pageSize=20").arreglo("courseWork").map { t ->
                val vence = t.optJSONObject("dueDate")
                val hora = t.optJSONObject("dueTime")
                PublicacionClassroom(
                    id = "t" + t.optString("id"),
                    cursoId = cursoId,
                    tipo = TipoPublicacion.TAREA,
                    titulo = t.optString("title").trim(),
                    texto = t.optString("description").trim(),
                    entrega = fechaEntregaClassroom(
                        vence?.entero("year"), vence?.entero("month"), vence?.entero("day"),
                        hora?.let { it.entero("hours") ?: 0 }, hora?.entero("minutes")
                    ),
                    link = t.optString("alternateLink").ifEmpty { null },
                    adjuntos = adjuntos(t.optJSONArray("materials")),
                    actualizada = momento(t.optString("updateTime"))
                )
            }
        }
        val avisos = runCatching {
            obtener(token, "$BASE/courses/$curso/announcements?orderBy=updateTime%20desc&pageSize=10").arreglo("announcements").map { a ->
                val texto = a.optString("text").trim()
                PublicacionClassroom(
                    id = "a" + a.optString("id"),
                    cursoId = cursoId,
                    tipo = TipoPublicacion.AVISO,
                    titulo = texto.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().take(80),
                    texto = texto,
                    link = a.optString("alternateLink").ifEmpty { null },
                    adjuntos = adjuntos(a.optJSONArray("materials")),
                    actualizada = momento(a.optString("updateTime"))
                )
            }
        }
        val materiales = runCatching {
            obtener(token, "$BASE/courses/$curso/courseWorkMaterials?orderBy=updateTime%20desc&pageSize=10").arreglo("courseWorkMaterial").map { m ->
                PublicacionClassroom(
                    id = "m" + m.optString("id"),
                    cursoId = cursoId,
                    tipo = TipoPublicacion.MATERIAL,
                    titulo = m.optString("title").trim(),
                    texto = m.optString("description").trim(),
                    link = m.optString("alternateLink").ifEmpty { null },
                    adjuntos = adjuntos(m.optJSONArray("materials")),
                    actualizada = momento(m.optString("updateTime"))
                )
            }
        }
        // Si fallaron las tres por falta de permiso, que se entere quien llama.
        val todas = listOf(tareas, avisos, materiales)
        if (todas.all { it.isFailure }) throw todas.first().exceptionOrNull()!!
        return todas.flatMap { it.getOrDefault(emptyList()) }
    }

    // Los archivos de Drive, links, videos y formularios adjuntos.
    private fun adjuntos(materiales: JSONArray?): List<AdjuntoClassroom> {
        if (materiales == null) return emptyList()
        return (0 until materiales.length()).mapNotNull { i ->
            val m = materiales.optJSONObject(i) ?: return@mapNotNull null
            m.optJSONObject("driveFile")?.optJSONObject("driveFile")?.let {
                return@mapNotNull AdjuntoClassroom(it.optString("title"), it.optString("alternateLink"), it.optString("id").ifEmpty { null })
            }
            m.optJSONObject("link")?.let { return@mapNotNull AdjuntoClassroom(it.optString("title").ifEmpty { it.optString("url") }, it.optString("url")) }
            m.optJSONObject("youtubeVideo")?.let { return@mapNotNull AdjuntoClassroom(it.optString("title"), it.optString("alternateLink")) }
            m.optJSONObject("form")?.let { return@mapNotNull AdjuntoClassroom(it.optString("title"), it.optString("formUrl")) }
            null
        }.filter { it.url.isNotBlank() }
    }

    private fun paginas(token: String, url: String, clave: String): List<JSONObject> {
        val todos = mutableListOf<JSONObject>()
        var pagina: String? = null
        repeat(5) {
            val respuesta = obtener(token, if (pagina == null) url else "$url&pageToken=${URLEncoder.encode(pagina, "UTF-8")}")
            todos += respuesta.arreglo(clave)
            pagina = respuesta.optString("nextPageToken").ifEmpty { null } ?: return todos
        }
        return todos
    }

    private fun obtener(token: String, url: String): JSONObject {
        val conexion = URL(url).openConnection() as HttpURLConnection
        try {
            conexion.connectTimeout = 15_000
            conexion.readTimeout = 20_000
            conexion.setRequestProperty("Authorization", "Bearer $token")
            conexion.setRequestProperty("Accept", "application/json")
            val codigo = conexion.responseCode
            if (codigo != HttpURLConnection.HTTP_OK) throw ErrorClassroom(codigo)
            return JSONObject(conexion.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
        } finally {
            conexion.disconnect()
        }
    }

    private fun JSONObject.arreglo(clave: String): List<JSONObject> {
        val a = optJSONArray(clave) ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }

    private fun JSONObject.entero(clave: String): Int? = if (has(clave)) optInt(clave) else null

    private fun momento(texto: String): LocalDateTime =
        runCatching { LocalDateTime.ofInstant(Instant.parse(texto), ZoneId.systemDefault()) }.getOrElse { LocalDateTime.now() }
}
