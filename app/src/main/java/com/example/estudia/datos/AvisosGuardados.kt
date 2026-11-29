package com.example.estudia.datos

import android.content.Context
import com.example.estudia.modelo.AvisoRecibido
import com.example.estudia.modelo.TipoAviso
import com.example.estudia.modelo.agregarAviso
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDateTime

// Dónde se guarda el historial de notificaciones: un JSON en las preferencias
// de la app (es poco y se lee entero). Lo usan Notificaciones.mostrar (que
// guarda cada aviso, también desde los workers) y la pantalla Notificaciones.
// Los StateFlow avisan a la pantalla cuando llega uno nuevo.
object AvisosGuardados {

    private const val ARCHIVO = "historial_avisos"
    private const val CLAVE_LISTA = "lista"
    private const val CLAVE_VISTO = "visto_hasta"

    private val lista = MutableStateFlow<List<AvisoRecibido>?>(null)
    private val visto = MutableStateFlow<LocalDateTime?>(null)
    private var cargado = false

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(ARCHIVO, Context.MODE_PRIVATE)

    @Synchronized
    private fun cargar(context: Context) {
        if (cargado) return
        val p = prefs(context)
        lista.value = leer(p.getString(CLAVE_LISTA, null))
        visto.value = p.getString(CLAVE_VISTO, null)?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        cargado = true
    }

    fun avisos(context: Context): StateFlow<List<AvisoRecibido>?> {
        cargar(context)
        return lista
    }

    fun vistoHasta(context: Context): StateFlow<LocalDateTime?> {
        cargar(context)
        return visto
    }

    @Synchronized
    fun guardar(context: Context, aviso: AvisoRecibido) {
        cargar(context)
        val nueva = agregarAviso(lista.value.orEmpty(), aviso)
        prefs(context).edit().putString(CLAVE_LISTA, escribir(nueva)).apply()
        lista.value = nueva
    }

    // Al abrir la pantalla: todo lo que hay queda como visto.
    @Synchronized
    fun marcarVistos(context: Context) {
        cargar(context)
        val ahora = LocalDateTime.now()
        prefs(context).edit().putString(CLAVE_VISTO, ahora.toString()).apply()
        visto.value = ahora
    }

    @Synchronized
    fun borrarTodo(context: Context) {
        cargar(context)
        prefs(context).edit().remove(CLAVE_LISTA).apply()
        lista.value = emptyList()
    }

    private fun escribir(avisos: List<AvisoRecibido>): String = JSONArray().apply {
        avisos.forEach {
            put(
                JSONObject()
                    .put("m", it.momento.toString())
                    .put("t", it.titulo)
                    .put("x", it.texto)
                    .put("k", it.tipo.name)
            )
        }
    }.toString()

    private fun leer(json: String?): List<AvisoRecibido> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arreglo = JSONArray(json)
            (0 until arreglo.length()).mapNotNull { i ->
                val o = arreglo.optJSONObject(i) ?: return@mapNotNull null
                val momento = runCatching { LocalDateTime.parse(o.optString("m")) }.getOrNull() ?: return@mapNotNull null
                val tipo = runCatching { TipoAviso.valueOf(o.optString("k")) }.getOrDefault(TipoAviso.OTRO)
                AvisoRecibido(momento, o.optString("t"), o.optString("x"), tipo)
            }
        }.getOrDefault(emptyList())
    }
}
