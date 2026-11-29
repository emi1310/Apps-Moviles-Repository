package com.example.estudia

import com.example.estudia.modelo.AvisoRecibido
import com.example.estudia.modelo.TipoAviso
import com.example.estudia.modelo.agregarAviso
import com.example.estudia.modelo.avisosPorDia
import com.example.estudia.modelo.avisosSinVer
import com.example.estudia.modelo.tipoDeAviso
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class HistorialAvisosTest {

    private fun aviso(momento: LocalDateTime, titulo: String = "Parcial", texto: String = "Mañana") =
        AvisoRecibido(momento, titulo, texto, TipoAviso.EVENTO)

    private val base = LocalDateTime.of(2026, 11, 28, 10, 0)

    @Test
    fun elTipoSaleDelIdYElAvisoDeSalidaNoSeGuarda() {
        assertEquals(TipoAviso.EVENTO, tipoDeAviso(1000 + 7))
        assertEquals(TipoAviso.TAREA, tipoDeAviso(500_000 + 3))
        assertEquals(TipoAviso.RESUMEN, tipoDeAviso(1))
        assertEquals(TipoAviso.RESUMEN, tipoDeAviso(5))
        assertEquals(TipoAviso.RACHA, tipoDeAviso(4))
        assertNull(tipoDeAviso(8))
        assertEquals(TipoAviso.CLASSROOM, tipoDeAviso(3_000_000))
        assertEquals(TipoAviso.CLASSROOM, tipoDeAviso(3_000_000 + 12_345))
    }

    @Test
    fun losNuevosVanPrimeroSinRepetidosYConTope() {
        var lista = agregarAviso(emptyList(), aviso(base))
        // El mismo aviso un minuto después no se duplica.
        lista = agregarAviso(lista, aviso(base.plusMinutes(1)))
        assertEquals(1, lista.size)
        // Uno distinto va adelante.
        lista = agregarAviso(lista, aviso(base.plusMinutes(2), titulo = "TP"))
        assertEquals("TP", lista.first().titulo)
        // El mismo aviso al otro día sí se guarda.
        lista = agregarAviso(lista, aviso(base.plusDays(1), titulo = "TP"))
        assertEquals(3, lista.size)
        // Con tope, se descartan los más viejos.
        val topada = agregarAviso(lista, aviso(base.plusDays(2), titulo = "Final"), maximo = 2)
        assertEquals(listOf("Final", "TP"), topada.map { it.titulo })
    }

    @Test
    fun cuentaLosSinVerYAgrupaPorDia() {
        val lista = listOf(aviso(base.plusDays(1)), aviso(base.plusHours(3), titulo = "B"), aviso(base, titulo = "A"))
        assertEquals(3, avisosSinVer(lista, null))
        assertEquals(1, avisosSinVer(lista, base.plusHours(5)))
        val grupos = avisosPorDia(lista)
        assertEquals(listOf(LocalDate.of(2026, 11, 29), LocalDate.of(2026, 11, 28)), grupos.map { it.first })
        assertEquals(listOf("B", "A"), grupos[1].second.map { it.titulo })
    }
}
