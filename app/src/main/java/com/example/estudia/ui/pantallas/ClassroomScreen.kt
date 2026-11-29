package com.example.estudia.ui.pantallas

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Assignment
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Download
import com.example.estudia.modelo.AdjuntoClassroom
import com.example.estudia.modelo.categoriaDeAdjunto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.material.icons.outlined.Campaign
import androidx.compose.material.icons.outlined.Class
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.estudia.EstudiaApp
import com.example.estudia.R
import com.example.estudia.datos.ClassroomGuardado
import com.example.estudia.datos.ClassroomWorker
import com.example.estudia.datos.ClienteClassroom
import com.example.estudia.datos.RevisarClassroom
import com.example.estudia.modelo.CURSO_IGNORADO
import com.example.estudia.modelo.CursoClassroom
import com.example.estudia.modelo.Materia
import com.example.estudia.modelo.PublicacionClassroom
import com.example.estudia.modelo.TipoPublicacion
import com.example.estudia.modelo.materiaDelCurso
import com.example.estudia.ui.componentes.DialogoApp
import com.example.estudia.ui.componentes.IconoVidrio
import com.example.estudia.ui.componentes.LocalAvisos
import com.example.estudia.ui.componentes.superficieVidrio
import com.example.estudia.ui.theme.BloqueAzul
import com.example.estudia.ui.theme.BloqueNaranja
import com.example.estudia.ui.theme.BloqueVerde
import com.example.estudia.ui.theme.BloqueVioleta
import com.google.android.gms.auth.api.identity.Identity
import kotlinx.coroutines.launch
import java.time.format.DateTimeFormatter

// Pantalla de Google Classroom (se abre desde Perfil). Sin conectar: qué hace
// y el botón para dar el permiso con la cuenta de Google. Conectado: cuándo
// se revisó, si crea las tareas, la materia de cada curso y lo último que se
// publicó (al tocarlo se abre en Classroom).
@Composable
fun ClassroomScreen(onVolver: () -> Unit) {
    val contexto = LocalContext.current
    val app = contexto.applicationContext as EstudiaApp
    val avisos = LocalAvisos.current
    val scope = rememberCoroutineScope()
    val estado = ClassroomGuardado.flujo(contexto).collectAsState().value ?: return
    val usuario by app.repositorio.usuarioActual.collectAsState(initial = null)
    val materias = usuario?.materias.orEmpty().filter { !it.archivada }
    var revisando by remember { mutableStateOf(false) }
    var desconectar by rememberSaveable { mutableStateOf(false) }

    val textoCancelado = stringResource(R.string.classroom_cancelado)
    val textoError = stringResource(R.string.classroom_resultado_error)
    val formatoResultado = stringResource(R.string.classroom_resultado)
    val formatoErrorConectar = stringResource(R.string.classroom_error_conectar)

    fun revisar() {
        if (revisando) return
        revisando = true
        scope.launch {
            val r = RevisarClassroom.revisar(contexto)
            revisando = false
            when {
                r.error -> avisos.mostrarTexto(textoError)
                !r.sinPermiso -> avisos.mostrarTexto(formatoResultado.format(r.novedades, r.tareasCreadas))
            }
        }
    }

    fun conectado() {
        ClassroomGuardado.cambiar(contexto) { it.copy(conectado = true, sinPermiso = false) }
        ClassroomWorker.programar(contexto, true)
        revisar()
    }

    // Si Google tiene que mostrar la elección de cuenta y el permiso, vuelve acá.
    val lanzador = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            runCatching { Identity.getAuthorizationClient(contexto).getAuthorizationResultFromIntent(r.data) }
                .onSuccess { conectado() }
                .onFailure { avisos.mostrarTexto(formatoErrorConectar.format(it.message.orEmpty())) }
        } else {
            avisos.mostrarTexto(textoCancelado)
        }
    }

    // ---------- Guardar un adjunto en la materia ----------
    // Hace falta además el permiso de leer los archivos de Drive: se pide
    // recién acá (una vez). Mientras Google lo muestra, queda "pendiente".
    var guardando by remember { mutableStateOf<String?>(null) }
    var pendiente by remember { mutableStateOf<Triple<PublicacionClassroom, AdjuntoClassroom, Materia>?>(null) }
    val textoErrorDescarga = stringResource(R.string.classroom_error_descarga)
    val textoErrorGrande = stringResource(R.string.classroom_error_grande)
    val textoErrorFormato = stringResource(R.string.classroom_error_formato)
    val formatoGuardado = stringResource(R.string.classroom_guardado_en)

    fun bajar(token: String, p: PublicacionClassroom, adjunto: AdjuntoClassroom, materia: Materia) {
        val driveId = adjunto.driveId ?: return
        guardando = driveId
        scope.launch {
            val descarga = runCatching {
                withContext(Dispatchers.IO) { ClienteClassroom.descargar(token, driveId, File(contexto.cacheDir, "drive")) }
            }
            descarga.onSuccess { d ->
                app.repositorio.guardarArchivoDescargado(materia.id, d.archivo, d.nombre, d.tipoMime, categoriaDeAdjunto(p.tipo))
                ClassroomGuardado.cambiar(contexto) { it.copy(guardados = it.guardados + driveId) }
                avisos.mostrarTexto(formatoGuardado.format(d.nombre, materia.nombre))
            }.onFailure { e ->
                val codigo = (e as? ClienteClassroom.ErrorClassroom)?.codigo
                avisos.mostrarTexto(
                    when (codigo) {
                        413 -> textoErrorGrande
                        415 -> textoErrorFormato
                        else -> textoErrorDescarga
                    }
                )
            }
            guardando = null
        }
    }

    val lanzadorDrive = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        val (p, adjunto, materia) = pendiente ?: return@rememberLauncherForActivityResult
        pendiente = null
        val token = if (r.resultCode == Activity.RESULT_OK) {
            runCatching { Identity.getAuthorizationClient(contexto).getAuthorizationResultFromIntent(r.data).accessToken }.getOrNull()
        } else null
        if (token != null) bajar(token, p, adjunto, materia) else avisos.mostrarTexto(textoCancelado)
    }

    fun guardarAdjunto(p: PublicacionClassroom, adjunto: AdjuntoClassroom, materia: Materia) {
        if (guardando != null) return
        Identity.getAuthorizationClient(contexto).authorize(ClienteClassroom.pedidoConDrive())
            .addOnSuccessListener { resultado ->
                val intento = resultado.pendingIntent
                val token = resultado.accessToken
                when {
                    resultado.hasResolution() && intento != null -> {
                        pendiente = Triple(p, adjunto, materia)
                        lanzadorDrive.launch(IntentSenderRequest.Builder(intento.intentSender).build())
                    }
                    token != null -> bajar(token, p, adjunto, materia)
                    else -> avisos.mostrarTexto(textoErrorDescarga)
                }
            }
            .addOnFailureListener { avisos.mostrarTexto(formatoErrorConectar.format(it.message.orEmpty())) }
    }

    fun pedirPermiso() {
        Identity.getAuthorizationClient(contexto).authorize(ClienteClassroom.pedido())
            .addOnSuccessListener { resultado ->
                val pendiente = resultado.pendingIntent
                if (resultado.hasResolution() && pendiente != null) {
                    lanzador.launch(IntentSenderRequest.Builder(pendiente.intentSender).build())
                } else {
                    conectado()
                }
            }
            .addOnFailureListener { avisos.mostrarTexto(formatoErrorConectar.format(it.message.orEmpty())) }
    }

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
                    Text(stringResource(R.string.classroom_titulo), style = MaterialTheme.typography.headlineSmall)
                    Text(
                        stringResource(R.string.classroom_subtitulo),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (estado.conectado) {
                    IconButton(onClick = { desconectar = true }) {
                        Icon(Icons.Outlined.LinkOff, contentDescription = stringResource(R.string.classroom_desconectar))
                    }
                }
            }
        }

        if (!estado.conectado) {
            item { TarjetaConectar(onConectar = ::pedirPermiso) }
            return@LazyColumn
        }

        item { ComoFunciona() }

        // Estado: última revisión, revisar ahora y crear tareas.
        item {
            Column(
                modifier = Modifier.fillMaxWidth().superficieVidrio(RoundedCornerShape(22.dp), hinchar = false).padding(16.dp)
            ) {
                if (estado.sinPermiso) {
                    Text(stringResource(R.string.classroom_sin_permiso), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = ::pedirPermiso, contentPadding = PaddingValues(0.dp)) { Text(stringResource(R.string.classroom_reconectar)) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        estado.ultimaRevision?.let { stringResource(R.string.classroom_ultima, it.format(DateTimeFormatter.ofPattern("dd/MM HH:mm"))) }
                            ?: stringResource(R.string.classroom_nunca),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(onClick = ::revisar, enabled = !revisando) {
                        if (revisando) CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                        else Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(if (revisando) R.string.classroom_revisando else R.string.classroom_revisar))
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.classroom_crear_tareas), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.classroom_crear_tareas_detalle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = estado.crearTareas,
                        onCheckedChange = { activo -> ClassroomGuardado.cambiar(contexto) { it.copy(crearTareas = activo) } }
                    )
                }
            }
        }

        // Cursos: a qué materia va cada uno.
        item { Titulo(stringResource(R.string.classroom_cursos)) }
        if (estado.cursos.isEmpty()) {
            item { TextoSuave(stringResource(if (estado.ultimaRevision == null) R.string.classroom_nunca else R.string.classroom_sin_cursos)) }
        }
        items(estado.cursos, key = { "curso" + it.id }) { curso ->
            FilaCurso(curso, estado.vinculos, materias) { materiaId ->
                ClassroomGuardado.cambiar(contexto) { it.copy(vinculos = it.vinculos + (curso.id to materiaId)) }
                // Con la materia nueva, se traen las tareas de ese curso.
                revisar()
            }
        }

        // Lo último publicado.
        item { Titulo(stringResource(R.string.classroom_recientes)) }
        if (estado.recientes.isEmpty()) {
            item { TextoSuave(stringResource(R.string.classroom_sin_recientes)) }
        }
        items(estado.recientes, key = { "pub" + it.id }) { p ->
            val curso = estado.cursos.firstOrNull { it.id == p.cursoId }
            val materia = curso?.let { materiaDelCurso(it, estado.vinculos, materias) }
            val nombre = materia?.nombre ?: curso?.nombre.orEmpty()
            fun abrir(url: String) {
                runCatching { contexto.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            FilaPublicacion(
                p, nombre,
                materia = materia,
                guardados = estado.guardados,
                guardando = guardando,
                onGuardar = { adjunto -> materia?.let { guardarAdjunto(p, adjunto, it) } },
                onAbrirAdjunto = ::abrir
            ) { p.link?.let(::abrir) }
        }
    }

    if (desconectar) {
        DialogoApp(
            titulo = stringResource(R.string.classroom_desconectar),
            icono = Icons.Outlined.LinkOff,
            textoConfirmar = stringResource(R.string.classroom_desconectar),
            onConfirmar = {
                ClassroomWorker.programar(contexto, false)
                ClassroomGuardado.borrar(contexto)
                desconectar = false
            },
            onCancelar = { desconectar = false },
            destructivo = true
        ) {
            Text(stringResource(R.string.classroom_desconectar_texto), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun TarjetaConectar(onConectar: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().superficieVidrio(RoundedCornerShape(22.dp), hinchar = false).padding(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconoVidrio(Icons.Outlined.Class, BloqueVerde, tamano = 64.dp)
        Spacer(modifier = Modifier.height(14.dp))
        Text(stringResource(R.string.classroom_explicacion), style = MaterialTheme.typography.bodyMedium)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(R.string.classroom_explicacion_cuenta),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onConectar, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.classroom_conectar)) }
    }
}

@Composable
private fun FilaCurso(curso: CursoClassroom, vinculos: Map<String, Int>, materias: List<Materia>, onElegir: (Int) -> Unit) {
    var abierto by rememberSaveable { mutableStateOf(false) }
    val ignorado = vinculos[curso.id] == CURSO_IGNORADO
    val materia = materiaDelCurso(curso, vinculos, materias)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().superficieVidrio(RoundedCornerShape(22.dp), hinchar = false).padding(14.dp)
    ) {
        IconoVidrio(Icons.Outlined.Class, if (ignorado) Color.Gray else BloqueVerde, tamano = 40.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(curso.nombre, style = MaterialTheme.typography.titleSmall)
            curso.seccion?.let { TextoSuave(stringResource(R.string.classroom_seccion, it)) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable(role = Role.Button) { abierto = true }.padding(vertical = 4.dp)
            ) {
                    Text(
                        when {
                            ignorado -> stringResource(R.string.classroom_ignorado)
                            materia != null -> stringResource(R.string.classroom_materia, materia.nombre)
                            else -> stringResource(R.string.classroom_sin_materia)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
        }
    }

    // Elegir la materia: una lista con la actual marcada (y "No seguir").
    if (abierto) {
        val actual = if (ignorado) CURSO_IGNORADO else materia?.id
        DialogoApp(
            titulo = stringResource(R.string.classroom_elegir_materia, curso.nombre),
            icono = Icons.Outlined.Class,
            textoConfirmar = null,
            onConfirmar = {},
            onCancelar = { abierto = false }
        ) {
            // Sin scroll propio: el diálogo ya se desliza (dos scrolls anidados cierran la app).
            Column {
                materias.forEach { m ->
                    OpcionMateria(m.nombre, actual == m.id) { abierto = false; onElegir(m.id) }
                }
                OpcionMateria(stringResource(R.string.classroom_no_seguir), actual == CURSO_IGNORADO) { abierto = false; onElegir(CURSO_IGNORADO) }
            }
        }
    }
}

@Composable
private fun OpcionMateria(texto: String, marcada: Boolean, onTocar: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.RadioButton, onClick = onTocar)
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        RadioButton(selected = marcada, onClick = null)
        Spacer(modifier = Modifier.width(8.dp))
        Text(texto, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(vertical = 10.dp))
    }
}

// Cómo funciona, en cuatro líneas (arriba de todo, una vez conectado).
@Composable
private fun ComoFunciona() {
    Column(
        modifier = Modifier.fillMaxWidth().superficieVidrio(RoundedCornerShape(22.dp), hinchar = false).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(stringResource(R.string.classroom_como_titulo), style = MaterialTheme.typography.titleSmall)
        listOf(R.string.classroom_como_1, R.string.classroom_como_2, R.string.classroom_como_3, R.string.classroom_como_4).forEachIndexed { i, texto ->
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    "${i + 1}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.width(18.dp)
                )
                Text(stringResource(texto), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun FilaPublicacion(
    p: PublicacionClassroom,
    curso: String,
    materia: Materia?,
    guardados: Set<String>,
    guardando: String?,
    onGuardar: (AdjuntoClassroom) -> Unit,
    onAbrirAdjunto: (String) -> Unit,
    onAbrir: () -> Unit
) {
    val (icono, color, tipo) = aspecto(p.tipo)
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .superficieVidrio(RoundedCornerShape(22.dp), hinchar = false)
            .clickable(enabled = p.link != null, role = Role.Button, onClick = onAbrir)
            .padding(14.dp)
    ) {
        IconoVidrio(icono, color, tamano = 40.dp)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("${stringResource(tipo)} · $curso", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(p.titulo.ifBlank { p.texto }, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (p.texto.isNotBlank() && p.texto != p.titulo) {
                Text(p.texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            p.entrega?.let {
                Text(
                    stringResource(R.string.classroom_entrega, it.format(DateTimeFormatter.ofPattern("dd/MM HH:mm"))),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            // Los adjuntos (PDF, comprimidos, documentos de Drive, links): cada
            // uno se abre en Drive o en el navegador.
            p.adjuntos.forEach { adjunto ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { onAbrirAdjunto(adjunto.url) }
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.Outlined.AttachFile, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        adjunto.titulo.ifBlank { stringResource(R.string.classroom_adjunto) },
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    // Guardarlo en los archivos de la materia (solo los de Drive).
                    val id = adjunto.driveId
                    when {
                        id == null || materia == null -> Unit
                        id in guardados -> Icon(
                            Icons.Outlined.CheckCircle,
                            contentDescription = stringResource(R.string.classroom_guardado),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        guardando == id -> CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                        else -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable(enabled = guardando == null, role = Role.Button) { onGuardar(adjunto) }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(stringResource(R.string.classroom_guardar), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}

private fun aspecto(tipo: TipoPublicacion): Triple<ImageVector, Color, Int> = when (tipo) {
    TipoPublicacion.TAREA -> Triple(Icons.Outlined.Assignment, BloqueVioleta, R.string.classroom_tarea)
    TipoPublicacion.AVISO -> Triple(Icons.Outlined.Campaign, BloqueNaranja, R.string.classroom_aviso)
    TipoPublicacion.MATERIAL -> Triple(Icons.Outlined.FolderOpen, BloqueAzul, R.string.classroom_material)
}

@Composable
private fun Titulo(texto: String) {
    Text(
        texto,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
    )
}

@Composable
private fun TextoSuave(texto: String) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
