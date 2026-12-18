package mx.telecom.evaluacion

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun FilesUnitsScreen(app: MainActivity) {
    val units = app.register.visits.groupBy { it.siteId }.values.sortedBy { it.first().site.lowercase() }
    var search by rememberSaveable { mutableStateOf("") }
    Title("Archivos Telecom")
    if (units.isEmpty()) {
        Body("Aquí aparecerán las unidades al registrar evaluaciones.")
        return
    }
    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Buscar unidad") })
    val filtered = units.filter {
        it.first().site.contains(search.trim(), ignoreCase = true) ||
            it.first().siteId.toString().contains(search.trim())
    }
    if (filtered.isEmpty()) Body("No hay unidades que coincidan.")
    filtered.forEach { visits ->
        val unit = visits.first()
        val roomCount = visits.map { it.roomId }.distinct().size
        val roomLabel = if (roomCount == 1) "1 cuarto" else "$roomCount cuartos"
        ListItem(unit.site, "ID ${unit.siteId} · ${unit.city} · $roomLabel", { app.openUnit(unit.siteId) },
            enabled = !app.busy)
    }
}

@Composable
internal fun UnitFileScreen(app: MainActivity) {
    val visits = app.register.visits.filter { it.siteId == app.selectedUnit }
    val unit = visits.firstOrNull()
    Title(unit?.site ?: "Archivos de unidad")
    if (unit != null) Body("ID ${unit.siteId} · ${unit.city}")
    if (visits.isEmpty()) {
        Body("Esta unidad aún no tiene evaluaciones.")
        return
    }
    val rooms = visits.groupBy { it.roomId }.values.sortedBy { it.first().room.lowercase() }
    rooms.forEach { roomVisits ->
        val roomName = roomVisits.first().room
        Heading(roomName)
        FileLinks(app, roomVisits, unit = false, emptyText = "Sin archivos generados para este cuarto.",
            showHeader = false)
    }
}

private data class FileRow(val item: Visit, val file: StoredFile)

@Composable
internal fun FileLinks(
    app: MainActivity,
    visits: List<Visit>,
    unit: Boolean = false,
    emptyText: String? = null,
    showHeader: Boolean = true
) {
    val result by produceState<Result<List<FileRow>>?>(null, visits, app.filesRevision, unit) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                visits.flatMap { entry -> app.storage.visitFiles(entry, includePhotos = unit).map { FileRow(entry, it) } }
                    .sortedWith(compareByDescending<FileRow> { it.file.time }.thenBy { it.file.name })
            }
        }
    }
    val state = result
    if (state == null) {
        if (unit || emptyText != null) Body("Abriendo archivos…")
        return
    }
    if (state.isFailure) {
        Body("No se pudieron consultar los archivos de la carpeta vinculada.", color = Red)
        return
    }
    val files = state.getOrThrow()
    if (files.isEmpty()) {
        if (emptyText != null) Body(emptyText)
        else if (unit) Body("Esta unidad aún no tiene archivos.")
        return
    }
    if (!unit && showHeader) Label("ARCHIVOS GENERADOS", color = Green)
    files.forEach { (visit, file) ->
        val detail = buildString {
            append(displayDate(file.time))
            if (unit) append(" · ${visit.room}")
            if (!file.mime.startsWith("image/") && file.time < visit.modified) append(" · Versión anterior")
        }
        ListItem(file.name, detail, { app.openFile(file) })
    }
}

@Composable
internal fun OfficialsDialog(
    close: () -> Unit,
    title: String = "Generar documentación completa",
    confirmLabel: String = "Generar PDF",
    generate: (List<Official>) -> Unit
) {
    var director by rememberSaveable { mutableStateOf("") }
    var admin by rememberSaveable { mutableStateOf("") }
    var conservation by rememberSaveable { mutableStateOf("") }
    val officials = Official.roles.zip(listOf(director, admin, conservation))
        .mapNotNull { (role, name) -> name.trim().takeIf { it.isNotBlank() }?.let { Official(it, role) } }
    val valid = runCatching { Official.validate(officials) }.isSuccess
    AlertDialog(onDismissRequest = close, title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Body("Captura el nombre de al menos dos funcionarios distintos en los cargos que correspondan.")
                listOf(director to { value: String -> director = value },
                    admin to { value: String -> admin = value },
                    conservation to { value: String -> conservation = value }).forEachIndexed { index, (name, change) ->
                    OutlinedTextField(name, { change(it.take(100)) }, Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text(Official.roles[index]) })
                }
                if (officials.size >= 2 && !valid) Body("Verifica que los nombres sean diferentes.", color = Red)
            }
        },
        confirmButton = { TextButton({ generate(officials) }, enabled = valid) { Text(confirmLabel) } },
        dismissButton = { TextButton(close) { Text("Cancelar") } })
}

@Composable
internal fun UpdateBanner(app: MainActivity) {
    val release = app.availableRelease ?: return
    Action("Actualizar a Telecom ${release.version}", app::installUpdate,
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), primary = true, enabled = !app.busy)
}

@Composable
internal fun UpdateAccess(app: MainActivity) {
    Boxed {
        Heading("Actualizaciones")
        Body("Telecom consulta automáticamente las nuevas versiones al abrirse.")
        Action("Buscar actualización", { app.checkForUpdate(showStatus = true) }, Modifier.fillMaxWidth(),
            enabled = !app.busy)
    }
}
