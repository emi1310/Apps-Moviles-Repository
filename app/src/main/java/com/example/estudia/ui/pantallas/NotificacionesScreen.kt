package com.example.estudia.ui.pantallas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Class
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Event
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.estudia.R
import com.example.estudia.datos.AvisosGuardados
import com.example.estudia.modelo.AvisoRecibido
import com.example.estudia.modelo.TipoAviso
import com.example.estudia.modelo.avisosPorDia
import com.example.estudia.ui.componentes.DialogoApp
import com.example.estudia.ui.componentes.EstadoVacio
import com.example.estudia.ui.componentes.IconoVidrio
import com.example.estudia.ui.componentes.superficieVidrio
import com.example.estudia.ui.theme.BloqueAzul
import com.example.estudia.ui.theme.BloqueNaranja
import com.example.estudia.ui.theme.BloqueVerde
import com.example.estudia.ui.theme.BloqueVioleta
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

// Pantalla "Notificaciones": todo lo que la app te avisó, agrupado por día
// (los más nuevos arriba). Se abre con la campanita de Inicio. Al entrar,
// todo queda como visto (se apaga el puntito de la campanita).
@Composable
fun NotificacionesScreen(onVolver: () -> Unit) {
    val contexto = LocalContext.current
    val avisos by AvisosGuardados.avisos(contexto).collectAsState()
    // Lo que se veía como nuevo al entrar (para marcarlo con un puntito).
    val vistoAlEntrar = remember { AvisosGuardados.vistoHasta(contexto).value }
    LaunchedEffect(Unit) { AvisosGuardados.marcarVistos(contexto) }
    var confirmarBorrar by rememberSaveable { mutableStateOf(false) }

    val lista = avisos.orEmpty()
    LazyColumn(
        modifier = Modifier.fillMaxSize().systemBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onVolver) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = stringResource(R.string.volver))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.notif_titulo), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.notif_subtitulo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (lista.isNotEmpty()) {
                    IconButton(onClick = { confirmarBorrar = true }) {
                        Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.notif_borrar_todo))
                    }
                }
            }
        }
        if (avisos != null && lista.isEmpty()) {
            item {
                EstadoVacio(Icons.Outlined.NotificationsNone, stringResource(R.string.notif_vacio_titulo), stringResource(R.string.notif_vacio_texto))
            }
        }
        avisosPorDia(lista).forEach { (dia, delDia) ->
            item(key = "dia$dia") {
                Text(
                    etiquetaDia(dia),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                )
            }
            items(delDia, key = { "${it.momento}${it.titulo}" }) { aviso ->
                FilaAviso(aviso, nuevo = vistoAlEntrar == null || aviso.momento.isAfter(vistoAlEntrar))
            }
        }
    }

    if (confirmarBorrar) {
        DialogoApp(
            titulo = stringResource(R.string.notif_borrar_todo),
            icono = Icons.Outlined.DeleteSweep,
            textoConfirmar = stringResource(R.string.notif_borrar),
            onConfirmar = {
                AvisosGuardados.borrarTodo(contexto)
                confirmarBorrar = false
            },
            onCancelar = { confirmarBorrar = false },
            destructivo = true
        ) {
            Text(stringResource(R.string.notif_borrar_texto), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// Un aviso: ícono de vidrio del color de su tipo, título, texto y la hora.
@Composable
private fun FilaAviso(aviso: AvisoRecibido, nuevo: Boolean) {
    val (icono, color) = aspectoAviso(aviso.tipo)
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .superficieVidrio(RoundedCornerShape(22.dp), hinchar = false)
            .semantics(mergeDescendants = true) {}
            .padding(14.dp)
    ) {
        IconoVidrio(icono, color, tamano = 42.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(aviso.titulo, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text(
                    aviso.momento.format(DateTimeFormatter.ofPattern("HH:mm")),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (nuevo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (aviso.texto.isNotBlank()) {
                Text(
                    aviso.texto,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (nuevo) {
                Text(
                    stringResource(R.string.notif_nuevo),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}

private fun aspectoAviso(tipo: TipoAviso): Pair<ImageVector, Color> = when (tipo) {
    TipoAviso.EVENTO -> Icons.Outlined.Event to BloqueAzul
    TipoAviso.TAREA -> Icons.Outlined.TaskAlt to BloqueVerde
    TipoAviso.RESUMEN -> Icons.Outlined.Today to BloqueVioleta
    TipoAviso.RACHA -> Icons.Outlined.LocalFireDepartment to BloqueNaranja
    TipoAviso.TEMPORIZADOR -> Icons.Outlined.Timer to BloqueVioleta
    TipoAviso.LLEGADA -> Icons.Outlined.Place to BloqueVerde
    TipoAviso.FINALES -> Icons.Outlined.WorkspacePremium to BloqueNaranja
    TipoAviso.CLASSROOM -> Icons.Outlined.Class to BloqueVerde
    TipoAviso.OTRO -> Icons.Outlined.Notifications to BloqueAzul
}

@Composable
private fun etiquetaDia(dia: LocalDate): String {
    val hoy = LocalDateTime.now().toLocalDate()
    val dias = stringArrayResource(R.array.dias_semana_largo)
    val meses = stringArrayResource(R.array.meses)
    return when (dia) {
        hoy -> stringResource(R.string.notif_hoy)
        hoy.minusDays(1) -> stringResource(R.string.notif_ayer)
        else -> stringResource(R.string.fecha_larga, dias[dia.dayOfWeek.value - 1], dia.dayOfMonth, meses[dia.monthValue - 1].lowercase())
    }
}
