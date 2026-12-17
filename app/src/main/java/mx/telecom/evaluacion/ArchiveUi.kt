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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun UnitList(app: MainActivity) {
    val units = app.register.visits.groupBy { it.siteId }.values.sortedBy { it.first().site.lowercase() }
    var search by rememberSaveable { mutableStateOf("") }
    Heading("Archivos por unidad")
    if (units.isEmpty()) {
        Body("Aquí aparecerán las unidades al registrar evaluaciones.")
        return
    }
    OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), singleLine = true,
        label = { Text("Buscar unidad") })
    val filtered = units.filter { it.first().site.contains(search.trim(), ignoreCase = true) ||
        it.first().siteId.toString().contains(search.trim()) }
    if (filtered.isEmpty()) Body("No hay unidades que coincidan.")
    filtered.forEach { visits ->
        val unit = visits.first()
        ListItem(unit.site, "ID ${unit.siteId} · ${unit.city}", { app.openUnit(unit.siteId) }, enabled = !app.busy)
    }
}

@Composable
internal fun UnitFileScreen(app: MainActivity) {
    val visits = app.register.visits.filter { it.siteId == app.selectedUnit }
    val unit = visits.firstOrNull()
    Title(unit?.site ?: "Archivos de unidad")
    if (unit != null) Body("ID ${unit.siteId} · ${unit.city}")
    FileLinks(app, visits, unit != null)
}

private data class FileRow(val item: Visit, val file: StoredFile)

@Composable
internal fun FileLinks(app: MainActivity, visits: List<Visit>, unit: Boolean = false) {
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
        if (unit) Body("Abriendo archivos…")
        return
    }
    if (state.isFailure) {
        Body("No se pudieron consultar los archivos de la carpeta vinculada.", color = Red)
        return
    }
    val files = state.getOrThrow()
    if (files.isEmpty()) {
        if (unit) Body("Esta unidad aún no tiene archivos.")
        return
    }
    if (!unit) Label("ARCHIVOS GENERADOS", color = Green)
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
internal fun OfficialsDialog(close: () -> Unit, generate: (List<Official>) -> Unit) {
    var director by rememberSaveable { mutableStateOf("") }
    var admin by rememberSaveable { mutableStateOf("") }
    var conservation by rememberSaveable { mutableStateOf("") }
    val officials = Official.roles.zip(listOf(director, admin, conservation))
        .mapNotNull { (role, name) -> name.trim().takeIf { it.isNotBlank() }?.let { Official(it, role) } }
    val valid = runCatching { Official.validate(officials) }.isSuccess
    AlertDialog(onDismissRequest = close, title = { Text("Oficio de evaluación") },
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
        confirmButton = { TextButton({ generate(officials) }, enabled = valid) { Text("Generar oficio") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } })
}

@Composable
internal fun UpdateBanner(app: MainActivity) {
    val release = app.availableRelease
    if (release == null) {
        if (app.updateAccessRequired && app.screen != Screen.PROFILE && app.register.profile != null) {
            TextButton({ app.go(Screen.PROFILE) }, enabled = !app.busy) { Text("Configurar acceso a actualizaciones") }
        }
        return
    }
    Action("Actualizar a Telecom ${release.version}", app::installUpdate,
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp), primary = true, enabled = !app.busy)
}

@Composable
internal fun UpdateAccess(app: MainActivity) {
    var form by remember { mutableStateOf(false) }
    Boxed {
        Heading("Actualizaciones")
        if (app.updateAccessRequired) Body("Si el repositorio es privado, configura un token con acceso de lectura.")
        else Body(if (app.updateAccessConfigured) "Acceso a GitHub configurado." else "Consulta automática de GitHub Releases.")
        Action("Buscar actualización", { app.checkForUpdate(showStatus = true) }, Modifier.fillMaxWidth(),
            enabled = !app.busy)
        Action(if (app.updateAccessConfigured) "Cambiar acceso a GitHub" else "Configurar acceso a GitHub",
            { form = true }, Modifier.fillMaxWidth(), enabled = !app.busy)
        if (app.updateAccessConfigured) TextButton({ app.configureUpdates(null) }, enabled = !app.busy) {
            Text("Retirar acceso")
        }
    }
    if (form) {
        var token by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { form = false }, title = { Text("Acceso a GitHub") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Body("Usa un token de alcance limitado al repositorio telecom_apk con permiso Contents de lectura.")
                    OutlinedTextField(token, { token = it.trim().take(300) }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(), label = { Text("Token de GitHub") },
                        visualTransformation = PasswordVisualTransformation())
                }
            },
            confirmButton = { TextButton({ form = false; app.configureUpdates(token) }, enabled = token.isNotBlank()) {
                Text("Guardar acceso")
            } },
            dismissButton = { TextButton({ form = false }) { Text("Cancelar") } })
    }
}
