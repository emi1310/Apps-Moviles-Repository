package com.example.estudia

import com.example.estudia.modelo.CURSO_IGNORADO
import com.example.estudia.modelo.CategoriaArchivo
import com.example.estudia.modelo.categoriaDeAdjunto
import com.example.estudia.modelo.exportacionDeDrive
import com.example.estudia.modelo.nombreDescargado
import com.example.estudia.modelo.CursoClassroom
import com.example.estudia.modelo.Materia
import com.example.estudia.modelo.PublicacionClassroom
import com.example.estudia.modelo.Tarea
import com.example.estudia.modelo.TipoPublicacion
import com.example.estudia.modelo.fechaEntregaClassroom
import com.example.estudia.modelo.juntarRecientes
import com.example.estudia.modelo.materiaDelCurso
import com.example.estudia.modelo.novedadesClassroom
import com.example.estudia.modelo.tareaDeClassroom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ClassroomTest {

    private val programacion = Materia(1, "Programación I", 0xFF6C5CE7, tareas = listOf(Tarea(1, "TP 1")))
    private val fisica = Materia(2, "Física I", 0xFF00B894)
    private val hoy = LocalDate.of(2026, 11, 28)

    private fun publicacion(id: String, tipo: TipoPublicacion = TipoPublicacion.TAREA, titulo: String = "TP 2", entrega: LocalDateTime? = null, dias: Long = 0) =
        PublicacionClassroom(id, "c1", tipo, titulo, "", entrega, actualizada = LocalDateTime.of(2026, 11, 20, 10, 0).plusDays(dias))

    @Test
    fun laEntregaPasaDeUtcALaHoraDelTelefono() {
        val argentina = ZoneId.of("America/Argentina/Buenos_Aires")
        // 02:59 UTC del 29 = 23:59 del 28 en Argentina.
        assertEquals(LocalDateTime.of(2026, 11, 28, 23, 59), fechaEntregaClassroom(2026, 11, 29, 2, 59, argentina))
        // Sin hora: el final del día.
        assertEquals(LocalDateTime.of(2026, 12, 5, 23, 59), fechaEntregaClassroom(2026, 12, 5, null, null, argentina))
        assertNull(fechaEntregaClassroom(null, 12, 5, null, null, argentina))
    }

    @Test
    fun elCursoVaALaMateriaElegidaOALaDeNombreParecido() {
        val materias = listOf(programacion, fisica)
        val curso = CursoClassroom("c1", "Física I")
        assertEquals(fisica, materiaDelCurso(curso, emptyMap(), materias))
        assertEquals(programacion, materiaDelCurso(curso, mapOf("c1" to 1), materias))
        assertNull(materiaDelCurso(curso, mapOf("c1" to CURSO_IGNORADO), materias))
        assertNull(materiaDelCurso(CursoClassroom("c2", "Inglés técnico"), emptyMap(), materias))
    }

    @Test
    fun losCursosConPrefijoOPluralEncuentranSuMateria() {
        val practica = Materia(3, "Práctica Profesionalizante II", 0)
        val ingles = Materia(4, "Inglés I", 0)
        val moviles = Materia(5, "Desarrollo de Aplicativos Móviles", 0)
        val materias = listOf(programacion, fisica, practica, ingles, moviles, Materia(6, "Programación", 0))
        assertEquals(6, materiaDelCurso(CursoClassroom("a", "TS DESOFT Programación"), emptyMap(), materias)?.id)
        assertEquals(3, materiaDelCurso(CursoClassroom("b", "TS DESOFT Prácticas Profesionalizantes II"), emptyMap(), materias)?.id)
        assertEquals(4, materiaDelCurso(CursoClassroom("c", "TS DESOFT Inglés I"), emptyMap(), materias)?.id)
        assertEquals(5, materiaDelCurso(CursoClassroom("d", "TS DESOFT Desarrollo de aplicativos móviles"), emptyMap(), materias)?.id)
        val objetos = Materia(7, "Desarrollo de Sistemas Orientado a Objetos", 0)
        assertEquals(7, materiaDelCurso(CursoClassroom("e", "TS DESOFT Desarrollo de sistemas Orientada a Objetos"), emptyMap(), materias + objetos)?.id)

    }

    @Test
    fun soloSeCreanTareasConFechaFuturaYQueNoEstenCargadas() {
        val manana = hoy.plusDays(1).atTime(23, 59)
        assertEquals("TP 2" to hoy.plusDays(1), tareaDeClassroom(publicacion("a", entrega = manana), programacion, hoy))
        // Ya está (mismo título, sin importar mayúsculas).
        assertNull(tareaDeClassroom(publicacion("b", titulo = "tp 1", entrega = manana), programacion, hoy))
        // Vencida, sin fecha o que no es tarea.
        assertNull(tareaDeClassroom(publicacion("c", entrega = hoy.minusDays(1).atTime(10, 0)), programacion, hoy))
        // Sin fecha: se trae sin fecha si es reciente; si es vieja, no.
        assertEquals("TP 2" to null, tareaDeClassroom(publicacion("d"), programacion, hoy))
        assertNull(tareaDeClassroom(publicacion("f", dias = -30), programacion, hoy))
        assertNull(tareaDeClassroom(publicacion("e", tipo = TipoPublicacion.AVISO, entrega = manana), programacion, hoy))
    }

    @Test
    fun losDocumentosDeGoogleSeBajanComoPdf() {
        assertEquals("application/pdf", exportacionDeDrive("application/vnd.google-apps.document"))
        assertEquals("application/pdf", exportacionDeDrive("application/vnd.google-apps.presentation"))
        assertNull(exportacionDeDrive("application/pdf"))
        assertNull(exportacionDeDrive("application/zip"))
        assertEquals("Guía 3.pdf", nombreDescargado("Guía 3", exportadoAPdf = true))
        assertEquals("apunte.PDF", nombreDescargado("apunte.PDF", exportadoAPdf = true))
        assertEquals("tp.zip", nombreDescargado(" tp.zip ", exportadoAPdf = false))
        assertEquals(CategoriaArchivo.TPS, categoriaDeAdjunto(TipoPublicacion.TAREA))
        assertEquals(CategoriaArchivo.TEORIA, categoriaDeAdjunto(TipoPublicacion.MATERIAL))
    }

    @Test
    fun novedadesYRecientesOrdenadas() {
        val todas = listOf(publicacion("a", dias = 1), publicacion("b", dias = 3), publicacion("c", dias = 2))
        assertEquals(listOf("b", "c"), novedadesClassroom(todas, setOf("a")).map { it.id })
        val recientes = juntarRecientes(listOf(publicacion("b", dias = 3)), todas)
        assertEquals(listOf("b", "c", "a"), recientes.map { it.id })
    }
}
