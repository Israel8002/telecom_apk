package mx.telecom.evaluacion

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
internal fun TelecomApp(app: MainActivity) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(app.message) {
        if (app.message.isNotEmpty()) {
            snack.showSnackbar(app.message)
            app.message = ""
        }
    }
    val back: () -> Unit = {
        if (!app.busy) when (app.screen) {
            Screen.QUESTION -> app.shift(-1)
            Screen.PHOTO -> app.lastQuestion()
            Screen.SUMMARY -> if (app.visit?.complete == true && app.visit?.step.isNullOrBlank()) {
                app.go(Screen.HISTORY)
            } else app.go(Screen.PHOTO)
            Screen.ROOM -> app.go(Screen.SITE)
            Screen.ALBUM, Screen.FILES_UNITS -> app.go(Screen.FILES)
            Screen.UNIT_FILES -> app.go(Screen.FILES_UNITS)
            Screen.ALBUM_UNIT -> app.go(Screen.ALBUM)
            else -> app.go(Screen.HOME)
        }
    }
    BackHandler(app.register.profile != null && app.screen !in setOf(Screen.HOME, Screen.LOADING), back)
    val sections = listOf(Screen.HOME, Screen.HISTORY, Screen.FILES)
    val main = app.screen in sections
    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = Carbon,
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            Surface(color = Carbon) {
                Column {
                    Header(app, back, main)
                    UpdateBanner(app)
                    if (app.busy) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp), color = Green,
                        trackColor = Border) else Spacer(Modifier.height(2.dp))
                }
            }
        },
        bottomBar = {
            if (main) {
                NavigationBar(containerColor = Panel) {
                    sections.zip(listOf("Inicio", "Historial", "Archivos")).zip(listOf("⌂", "≡", "▤"))
                        .forEach { (tab, icon) ->
                            NavigationBarItem(selected = app.screen == tab.first, onClick = { app.go(tab.first) },
                                enabled = !app.busy, icon = { Text(icon, fontSize = 21.sp) },
                                label = { Text(tab.second) })
                        }
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).imePadding(), contentAlignment = Alignment.TopCenter) {
            key(app.screen) {
                val area = Modifier.widthIn(max = 620.dp).fillMaxSize()
                when (app.screen) {
                    Screen.LOADING -> Box(area, contentAlignment = Alignment.Center) { Body("Abriendo registro…") }
                    Screen.QUESTION -> app.visit?.let { QuestionScreen(app, it, area) }
                    Screen.SITE -> SiteScreen(app, area)
                    Screen.HISTORY -> HistoryScreen(app, area)
                    else -> Column(area.verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (app.screen) {
                            Screen.PROFILE -> ProfileScreen(app)
                            Screen.HOME -> HomeScreen(app)
                            Screen.ROOM -> RoomScreen(app)
                            Screen.PHOTO -> app.visit?.let { PhotoScreen(app, it) }
                            Screen.SUMMARY -> app.visit?.let { SummaryScreen(app, it) }
                            Screen.FILES -> FileScreen(app)
                            Screen.FILES_UNITS -> FilesUnitsScreen(app)
                            Screen.UNIT_FILES -> UnitFileScreen(app)
                            Screen.ALBUM -> AlbumScreen(app)
                            Screen.ALBUM_UNIT -> AlbumUnitScreen(app)
                            else -> Unit
                        }
                        Error(app)
                    }
                }
            }
        }
        }
        app.previewPdf?.let { file ->
            PdfViewer(app, file) { app.previewPdf = null }
        }
    }
}

@Composable
private fun Header(app: MainActivity, back: () -> Unit, main: Boolean) {
    Column(Modifier.padding(horizontal = 16.dp).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!main && app.screen != Screen.LOADING && app.register.profile != null) {
                TextButton(back, enabled = !app.busy) { Text("‹ Atrás") }
            } else {
                Image(painterResource(R.drawable.telecom_icon), null, Modifier.size(34.dp))
                Spacer(Modifier.size(9.dp))
            }
            Text("Telecom", Modifier.weight(1f), color = Ink, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
            if (main) TextButton({ app.go(Screen.PROFILE) }, enabled = !app.busy) { Text("Perfil") }
        }
        HorizontalDivider(color = Border)
    }
}

@Composable
private fun ProfileScreen(app: MainActivity) {
    val previous = app.register.profile
    var number by rememberSaveable(previous?.number) { mutableStateOf(previous?.number.orEmpty()) }
    var name by rememberSaveable(previous?.name) { mutableStateOf(previous?.name.orEmpty()) }
    var cities by rememberSaveable(previous?.cities?.joinToString()) {
        mutableStateOf<List<String>>(ArrayList(previous?.cities.orEmpty()))
    }
    Title(if (previous == null) "Configura tu perfil" else "Perfil del evaluador")
    Body("Selecciona las ciudades donde realizas visitas. Puedes cambiar esta selección en cualquier momento.")
    Boxed {
        Label("ALMACENAMIENTO", color = Green)
        if (app.linked) {
            Body("Carpeta vinculada · telecom_docs")
        } else {
            Body("En Descargas, crea o selecciona la subcarpeta Telecom.")
            Action("Vincular carpeta", app::link, Modifier.fillMaxWidth(), primary = true, enabled = !app.busy)
        }
    }
    OutlinedTextField(number, { number = it.filter { digit -> digit in '0'..'9' } },
        Modifier.fillMaxWidth(), label = { Text("Matrícula") },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Nombre del evaluador") },
        singleLine = true)
    Heading("Ciudades")
    app.catalog.cities.forEach { city ->
        val selected = city.id in cities
        val toggle = { cities = ArrayList(if (selected) cities - city.id else cities + city.id) }
        Surface(shape = Tile, color = if (selected) GreenPanel else Panel, border = BorderStroke(1.dp, Border)) {
            Row(Modifier.fillMaxWidth().selectable(selected, onClick = toggle, role = Role.Checkbox)
                .heightIn(min = 50.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(city.name, Modifier.weight(1f), color = Ink)
                Checkbox(selected, onCheckedChange = null)
            }
        }
    }
    Action("Guardar perfil", { app.profile(number, name, cities.toSet()) }, Modifier.fillMaxWidth(),
        primary = true, enabled = app.linked && !app.busy)
    if (!app.isDemo) UpdateAccess(app)
    Boxed {
        Heading("Datos Generales")
        Body("Versión: ${app.appVersion.ifBlank { "-" }}", color = Ink)
        Body("Desarrollo: LSC Israel Díaz", color = Ink)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body("Website: ", color = Ink)
            Text(
                "Dev GitHUB",
                color = Green,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable { app.openUrl("https://github.com/Israel8002") }
            )
        }
    }
}

@Composable
private fun HomeScreen(app: MainActivity) {
    val profile = app.register.profile ?: return
    val mine = app.register.visits.filter { it.cityId in profile.cities }
    val draft = mine.filterNot { it.complete }.maxByOrNull { it.modified }
    val latest = mine.filter { it.complete }.sortedByDescending { it.modified }.take(4)
    var deleteDraft by remember { mutableStateOf<Visit?>(null) }
    Boxed(highlighted = true) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Heading("Nueva evaluación")
                Body("Elige una unidad y el cuarto que vas a inspeccionar.")
            }
            RackIcon(Modifier.padding(start = 8.dp))
        }
        Action("Iniciar evaluación  →", { app.go(Screen.SITE) }, Modifier.fillMaxWidth(), primary = true)
    }
    if (draft != null) {
        Label("EN CURSO", color = Amber)
        Boxed {
            Column(Modifier.fillMaxWidth().clickable(enabled = !app.busy) { app.resume(draft) },
                verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Continuar borrador", Modifier.weight(1f), color = Ink, fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold)
                    Text("›", color = Green, fontSize = 23.sp)
                }
                Body("${draft.site} · ${draft.room}")
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ deleteDraft = draft }, enabled = !app.busy) { Text("Borrar", color = Red) }
            }
        }
    }
    if (latest.isNotEmpty()) {
        Label("ÚLTIMAS EVALUACIONES")
        latest.forEach { entry ->
            ListItem(entry.site, "${entry.room} · ${displayDate(entry.created)}", { app.resume(entry) })
        }
    }
    deleteDraft?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteDraft = null },
            title = { Text("Eliminar borrador") },
            text = { Text("¿Eliminar el borrador de ${item.site} (${item.room}) y sus archivos?") },
            confirmButton = {
                TextButton({ deleteDraft = null; app.delete(item, returnTo = Screen.HOME) }) {
                    Text("Borrar", color = Red)
                }
            },
            dismissButton = { TextButton({ deleteDraft = null }) { Text("Cancelar") } }
        )
    }
}

@Composable
private fun SiteScreen(app: MainActivity, modifier: Modifier) {
    val profile = app.register.profile ?: return
    var query by rememberSaveable { mutableStateOf("") }
    var cityId by rememberSaveable { mutableStateOf("") }
    val cities = app.catalog.cities.filter { it.id in profile.cities }
    val sites = app.catalog.sites.filter {
        it.cityId in profile.cities && (cityId.isEmpty() || it.cityId == cityId) &&
            listOf(it.name, it.type).any { field -> field.contains(query.trim(), ignoreCase = true) }
    }.sortedBy { it.name }
    Column(modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(4.dp))
        Label("IDENTIFICAR VISITA", color = Green)
        Title("Selecciona la unidad")
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Buscar unidad") },
            singleLine = true)
        CityFilter(cities, cityId, { cityId = it.takeUnless { id -> id == "*" }.orEmpty() }, "Ciudades del perfil")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sites.isEmpty()) item { Body("No hay unidades que coincidan con la búsqueda.") }
            cities.forEach { city ->
                val group = sites.filter { it.cityId == city.id }
                if (group.isNotEmpty()) {
                    item("city-${city.id}") { Label(city.name.uppercase(Locale.ROOT), color = Green) }
                    items(group, key = { it.id }) { site -> ListItem(site.name, site.type, { app.select(site) }) }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun RoomScreen(app: MainActivity) {
    val site = app.site ?: return
    Label("IDENTIFICAR VISITA", color = Green)
    Title("Selecciona el cuarto")
    Body(site.name, color = Ink)
    val rooms = app.catalog.rooms.filter { it.siteId == site.id }
    if (rooms.isEmpty()) Body("Esta unidad no tiene cuartos en el catálogo.")
    rooms.forEach { room ->
        ListItem(room.name, "Cuarto de telecomunicaciones", { app.start(room) }, enabled = !app.busy)
    }
}

@Composable
private fun VisitCard(item: Visit, label: String, total: Int = 0, current: Int = 0) {
    Boxed {
        Label(label, color = if (item.complete) Green else Amber)
        Text(item.site, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        Body("${item.room} · ${item.city}")
        if (total > 0) StepStrip(total, current)
    }
}

@Composable
private fun QuestionScreen(app: MainActivity, item: Visit, modifier: Modifier) {
    val questions = app.catalog.visible(item.answers)
    val question = questions.firstOrNull { it.id == app.questionId } ?: return
    val section = app.catalog.sections.first { it.id == question.section }
    val sectionIndex = app.catalog.sections.indexOf(section)
    val sectionQuestions = questions.filter { it.section == question.section }
    val current = item.answers[question.id].orEmpty()
    Column(modifier.padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(14.dp))
        VisitCard(item, "${item.status.uppercase(Locale.ROOT)}  /  ${sectionIndex + 1} DE ${app.catalog.sections.size}",
            app.catalog.sections.size, sectionIndex)
        key(question.id) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label("${section.name.uppercase(Locale.ROOT)}  /  ${sectionQuestions.indexOf(question) + 1} DE ${sectionQuestions.size}",
                    color = Green)
                Title(question.title)
                Body(question.description)
                Label(if (question.required) "RESPUESTA OBLIGATORIA" else "RESPUESTA OPCIONAL")
                if (question.type == "radio") {
                    question.options.forEach { option ->
                        val selected = current == option
                        Surface(shape = Tile, color = if (selected) GreenPanel else Panel,
                            border = BorderStroke(1.dp, if (selected) Green else Border)) {
                            Row(Modifier.fillMaxWidth().selectable(selected, enabled = !app.busy,
                                role = Role.RadioButton, onClick = { app.answer(question, option) })
                                .heightIn(min = 54.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected, onClick = null)
                                Text(option, Modifier.padding(start = 12.dp), color = Ink, fontSize = 16.sp)
                            }
                        }
                    }
                } else {
                    val numeric = question.type == "number"
                    OutlinedTextField(current, { app.answer(question, it.take(if (numeric) 8 else 4000)) },
                        Modifier.fillMaxWidth(), label = { Text(if (numeric) "Cantidad" else "Observaciones") },
                        enabled = !app.busy, singleLine = numeric, minLines = if (numeric) 1 else 4,
                        keyboardOptions = KeyboardOptions(keyboardType = if (numeric) KeyboardType.Number else KeyboardType.Text))
                }
                Error(app)
            }
        }
        HorizontalDivider(color = Border)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action("Anterior", { app.shift(-1) }, Modifier.weight(1f), enabled = !app.busy)
            Action("Siguiente", { app.shift(1) }, Modifier.weight(1f), primary = true, enabled = !app.busy)
        }
        if (!app.editingComplete) {
            TextButton(app::leaveDraft, Modifier.align(Alignment.CenterHorizontally), enabled = !app.busy) {
                Text("Guardar borrador")
            }
        } else {
            Action("Guardar edición", app::finalizeVisit, Modifier.fillMaxWidth().padding(vertical = 9.dp),
                primary = true, enabled = !app.busy)
        }
    }
}

@Composable
private fun Error(app: MainActivity) {
    if (app.error.isNotBlank()) Body(app.error, color = Red)
}

@Composable
private fun CityFilter(cities: List<City>, selected: String, choose: (String) -> Unit, default: String) {
    var open by remember { mutableStateOf(false) }
    Action(cities.firstOrNull { it.id == selected }?.name ?: if (selected == "*") "Todas las ciudades" else default,
        { open = true }, Modifier.fillMaxWidth())
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Filtrar por ciudad") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton({ choose(""); open = false }) { Text(default) }
                if (default == "Ciudades del perfil" && cities.size > 1) {
                    TextButton({ choose("*"); open = false }) { Text("Todas las ciudades") }
                }
                cities.forEach { city ->
                    TextButton({ choose(city.id); open = false }) { Text(city.name) }
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text("Cerrar") } })
}

@Composable
private fun HistoryScreen(app: MainActivity, modifier: Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    var city by rememberSaveable { mutableStateOf("") }
    var format by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf<Visit?>(null) }
    val selectedCities = app.register.profile?.cities.orEmpty()
    val records = app.register.visits.filter { visit ->
        val matchesCity = when (city) {
            "*" -> true
            "" -> visit.cityId in selectedCities
            else -> visit.cityId == city
        }
        matchesCity && listOf(visit.id, visit.folio, visit.officeNumber, visit.site, visit.room, visit.createdDisplay).any {
            it.contains(query.trim(), ignoreCase = true)
        }
    }.sortedByDescending { it.modified }
    Column(modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(4.dp))
        Title("Historial")
        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Folio, unidad, cuarto o fecha") },
            singleLine = true)
        CityFilter(app.catalog.cities, city, { city = it }, "Ciudades del perfil")
        Error(app)
        if (records.isNotEmpty()) {
            Action("Exportar resultados (${records.size})", { format = true }, Modifier.fillMaxWidth(), enabled = !app.busy)
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (records.isEmpty()) item { Body("No hay evaluaciones para este filtro.") }
            items(records, key = { it.id }) { record ->
                ListItem(record.site, "${record.room}\n${record.status} · ${displayDate(record.created)}",
                    { app.resume(record) }, enabled = !app.busy)
                TextButton({ delete = record }, enabled = !app.busy) { Text("Eliminar", color = Red) }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
    delete?.let { record ->
        AlertDialog(onDismissRequest = { delete = null }, title = { Text("Eliminar evaluación") },
            text = { Text("¿Eliminar el folio ${record.folio} y sus archivos individuales?") },
            confirmButton = { TextButton({ delete = null; app.delete(record) }) { Text("Eliminar") } },
            dismissButton = { TextButton({ delete = null }) { Text("Cancelar") } })
    }
    if (format) ExportDialog("Exportar resultados", { format = false }) { type, share ->
        format = false
        app.export(null, records, type, share)
    }
}

@Composable
private fun PhotoScreen(app: MainActivity, item: Visit) {
    VisitCard(item, "EVIDENCIA FOTOGRÁFICA")
    Title("Documenta el cuarto")
    Body("Adjunta las fotos que correspondan a esta evaluación.")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Action("Tomar foto", { app.photo(true) }, Modifier.weight(1f), enabled = !app.busy)
        Action("Elegir foto", { app.photo(false) }, Modifier.weight(1f), enabled = !app.busy)
    }
    if (item.photos.isEmpty()) Body("Aún no hay fotografías en este folio.")
    item.photos.forEachIndexed { position, photo ->
        PhotoCard(app, item, photo, item.photoLabel(photo, position), editable = true)
    }
    Action("Revisar evaluación", app::review, Modifier.fillMaxWidth(), primary = true, enabled = !app.busy)
    if (!app.editingComplete) {
        Action("Guardar borrador", app::leaveDraft, Modifier.fillMaxWidth(), enabled = !app.busy)
    }
}

@Composable
private fun PhotoCard(app: MainActivity, visit: Visit, photo: Photo, title: String, editable: Boolean) {
    var thumbnail by remember(photo.name) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(photo.name) { mutableStateOf(true) }
    var full by remember(photo.name) { mutableStateOf(false) }
    LaunchedEffect(photo.name) {
        thumbnail = withContext(Dispatchers.IO) {
            runCatching { app.storage.photoUri(visit, photo)?.let { readImage(app, it, 700) } }.getOrNull()
        }
        loading = false
    }
    Boxed {
        Heading(title)
        val image = thumbnail
        if (image != null) {
            Image(image.asImageBitmap(), title, Modifier.fillMaxWidth().height(180.dp).clickable { full = true },
                contentScale = ContentScale.Crop)
        } else Body(if (loading) "Abriendo fotografía…" else "Fotografía no disponible.")
        if (editable) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ app.photo(false, photo) }, enabled = !app.busy) { Text("Reemplazar") }
            TextButton({ app.remove(photo) }, enabled = !app.busy) { Text("Quitar", color = Red) }
        }
    }
    if (full) {
        var large by remember { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(photo.name) {
            large = withContext(Dispatchers.IO) {
                runCatching { app.storage.photoUri(visit, photo)?.let { readImage(app, it, 1800) } }.getOrNull()
            }
        }
        AlertDialog(onDismissRequest = { full = false }, title = { Text(title) },
            text = { (large ?: thumbnail)?.let {
                Image(it.asImageBitmap(), title, Modifier.fillMaxWidth(), contentScale = ContentScale.Fit)
            } },
            confirmButton = { TextButton({ full = false }) { Text("Cerrar") } })
    }
}

@Composable
private fun SummaryScreen(app: MainActivity, item: Visit) {
    var showAnswers by rememberSaveable { mutableStateOf(false) }
    var export by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var officerForm by remember { mutableStateOf(false) }
    var exportOfficials by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val published = item.complete && item.step.isBlank()
    val current = app.register.visits.find { it.id == item.id } ?: item
    val visible = app.catalog.visible(item.answers)
    val findings = app.catalog.findings(item.answers)
    VisitCard(item, item.status.uppercase(Locale.ROOT))
    if (published) FileLinks(app, listOf(current))
    Title(if (published) "Evaluación guardada" else "Revisa la evaluación")
    Boxed {
        Label(item.folio, color = Green)
        Body("Creación · ${item.createdDisplay}", color = Ink)
        Body("Evaluador · ${item.evaluator}")
        Body("${visible.count { item.answers[it.id].orEmpty().isNotBlank() }} de ${visible.size} respuestas · ${photoCount(item.photos.size)}")
    }
    if (published) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("Editar", { showAnswers = true }, Modifier.weight(1f), enabled = !app.busy)
            Action("Exportar", { export = true }, Modifier.weight(1f), primary = true, enabled = !app.busy)
        }
        Action("Generar Documentación Completa", { officerForm = true }, Modifier.fillMaxWidth(), enabled = !app.busy)
    } else {
        Action(if (app.editingComplete) "Guardar edición" else "Guardar evaluación", app::finalizeVisit,
            Modifier.fillMaxWidth(), primary = true, enabled = !app.busy)
        if (!app.editingComplete) Action("Guardar borrador", app::leaveDraft, Modifier.fillMaxWidth(), enabled = !app.busy)
    }
    if (!published) {
        Action(if (showAnswers) "Ocultar respuestas" else "Ver respuestas", { showAnswers = !showAnswers },
            Modifier.fillMaxWidth())
        if (showAnswers) visible.forEach { question ->
            ListItem(question.title, item.answers[question.id].orEmpty().ifBlank { "Sin respuesta" },
                { app.editQuestion(question) }, enabled = !app.busy)
        }
    } else if (showAnswers) {
        AlertDialog(onDismissRequest = { showAnswers = false }, title = { Text("Editar evaluación") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(visible, key = { it.id }) { question ->
                        ListItem(question.title, item.answers[question.id].orEmpty().ifBlank { "Sin respuesta" },
                            { showAnswers = false; app.editQuestion(question) }, enabled = !app.busy)
                    }
                }
            },
            confirmButton = { TextButton({ showAnswers = false; app.resume(current, edit = true) }) {
                Text("Editar desde el inicio")
            } },
            dismissButton = { TextButton({ showAnswers = false }) { Text("Cerrar") } })
    }
    Heading("Hallazgos")
    if (findings.isEmpty()) Body("Sin hallazgos registrados.")
    findings.forEach {
        Boxed {
            Label(it.question.severity.uppercase(Locale.ROOT), color = Amber)
            Body(it.text, color = Ink)
        }
    }
    val notes = visible.firstOrNull { it.field == "observacionesTexto" }?.let { item.answers[it.id] }.orEmpty()
    if (notes.isNotBlank()) {
        Heading("Observaciones")
        Body(notes)
    }
    if (item.photos.isNotEmpty()) {
        Heading("Evidencias")
        item.photos.forEachIndexed { index, photo -> PhotoCard(app, item, photo, item.photoLabel(photo, index), false) }
    }
    if (!published) TextButton({ delete = true }, enabled = !app.busy) { Text("Eliminar evaluación", color = Red) }
    if (export) VisitExportDialog(close = { export = false }) { format, shareNow ->
        export = false
        if (format == "PDF_COMPLETO" || format == "ZIP") {
            exportOfficials = format to shareNow
        } else {
            app.export(current, emptyList(), format, share = shareNow, askShare = !shareNow)
        }
    }
    exportOfficials?.let { (format, shareNow) ->
        val isZip = format == "ZIP"
        OfficialsDialog(
            close = { exportOfficials = null },
            title = if (isZip) "Exportar ZIP completo" else "Exportar documentación completa",
            confirmLabel = if (isZip) "Generar ZIP" else "Generar PDF"
        ) { officials ->
            exportOfficials = null
            app.export(current, emptyList(), format, share = shareNow, officials = officials, askShare = !shareNow)
        }
    }
    if (app.pendingShareExports != null) {
        AlertDialog(
            onDismissRequest = app::clearPendingShareExports,
            title = { Text("Archivos generados") },
            text = { Text("Archivos generados correctamente. ¿Desea enviarlos o guardarlos?") },
            confirmButton = { TextButton(app::sharePendingExports) { Text("Enviar") } },
            dismissButton = { TextButton(app::clearPendingShareExports) { Text("Guardar") } }
        )
    }
    if (officerForm) OfficialsDialog({ officerForm = false }) {
        officerForm = false
        app.generateDocumentation(current, it)
    }
    if (delete) AlertDialog(onDismissRequest = { delete = false }, title = { Text("Eliminar evaluación") },
        text = { Text("¿Eliminar el folio ${item.folio} y sus archivos individuales?") },
        confirmButton = { TextButton({ delete = false; app.delete(current) }) { Text("Eliminar", color = Red) } },
        dismissButton = { TextButton({ delete = false }) { Text("Cancelar") } })
}

@Composable
private fun FileScreen(app: MainActivity) {
    Title("Archivos")
    Surface(Modifier.fillMaxWidth(), shape = Tile, color = Panel, border = BorderStroke(1.dp, Border)) {
        Row(
            Modifier.fillMaxWidth().clickable(enabled = !app.busy, role = Role.Button, onClick = app::openLinkedFolder)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Label("CARPETA VINCULADA", color = Green)
                Heading("telecom_docs")
            }
            Text("›", Modifier.padding(start = 12.dp), color = Green, fontSize = 23.sp)
        }
    }
    val photos = app.register.visits.sumOf { it.photos.size }
    val units = app.register.visits.map { it.siteId }.distinct().size
    val unitLabel = if (units == 1) "1 unidad evaluada" else "$units unidades evaluadas"
    ListItem("Álbum Telecom", "${photoCount(photos)} en el álbum", { app.go(Screen.ALBUM) })
    ListItem("Archivos Telecom", unitLabel, { app.go(Screen.FILES_UNITS) })
}

@Composable
private fun AlbumScreen(app: MainActivity) {
    Title("Álbum Telecom")
    val units = app.register.visits.groupBy { it.siteId }.values.sortedBy { it.first().site.lowercase() }
    var search by rememberSaveable { mutableStateOf("") }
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
        val count = visits.sumOf { it.photos.size }
        ListItem(unit.site, "ID ${unit.siteId} · ${unit.city} · ${photoCount(count)}",
            { app.openAlbumUnit(unit.siteId) }, enabled = !app.busy)
    }
}

@Composable
private fun AlbumUnitScreen(app: MainActivity) {
    val visits = app.register.visits.filter { it.siteId == app.selectedUnit }
    val unit = visits.firstOrNull()
    Title(unit?.site ?: "Álbum de unidad")
    if (unit != null) Body("ID ${unit.siteId} · ${unit.city}")
    if (visits.isEmpty()) {
        Body("Esta unidad aún no tiene evaluaciones.")
        return
    }
    val rooms = visits.groupBy { it.roomId }.values.sortedBy { it.first().room.lowercase() }
    rooms.forEach { roomVisits ->
        val roomName = roomVisits.first().room
        val roomPhotos = roomVisits.filter { it.photos.isNotEmpty() }.sortedByDescending { it.modified }
        Heading(roomName)
        if (roomPhotos.isEmpty()) {
            Body("Sin fotografías registradas en este cuarto.")
        } else {
            roomPhotos.forEach { item ->
                if (roomPhotos.size > 1) Body("${item.folio} · ${displayDate(item.created)}")
                item.photos.forEachIndexed { index, photo ->
                    PhotoCard(app, item, photo, item.photoLabel(photo, index), false)
                }
            }
        }
    }
}

@Composable
private fun VisitExportDialog(close: () -> Unit, proceed: (String, Boolean) -> Unit) {
    var format by remember { mutableStateOf("PDF_COMPLETO") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Exportar evaluación") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    Triple("PDF_COMPLETO", "PDF Documentación completa", "Oficio, evaluación y reporte fotográfico"),
                    Triple("Excel", "Excel de respuestas", "Datos y respuestas en .xlsx"),
                    Triple("ZIP", "ZIP Completo", "Excel, PDF documentación completa y fotos")
                ).forEach { (type, label, detail) ->
                    Row(
                        Modifier.fillMaxWidth().selectable(format == type, role = Role.RadioButton,
                            onClick = { format = type }).heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(format == type, onClick = null)
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(label)
                            Body(detail)
                        }
                    }
                }
            }
        },
        confirmButton = {
            val pad = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 4.dp)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                TextButton(close, contentPadding = pad) { Text("Cancelar") }
                TextButton({ proceed(format, false) }, contentPadding = pad) { Text("Generar") }
                TextButton({ proceed(format, true) }, contentPadding = pad) { Text("Compartir") }
            }
        }
    )
}

@Composable
private fun ExportDialog(title: String, close: () -> Unit, combined: Boolean = false, export: (String, Boolean) -> Unit) {
    var format by remember { mutableStateOf("PDF") }
    var share by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = close, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val formats = listOf("PDF" to if (combined) "Evaluación y reporte fotográfico" else "Informe",
                    "Excel" to "Datos y respuestas", "ZIP" to "PDF, Excel y fotos")
                (formats + if (combined) listOf("PDF + Excel" to "Dos archivos individuales") else emptyList())
                    .forEach { (type, detail) ->
                        Row(Modifier.fillMaxWidth().selectable(format == type, role = Role.RadioButton,
                            onClick = { format = type }).heightIn(min = 52.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(format == type, onClick = null)
                            Column(Modifier.padding(start = 10.dp)) {
                                Text(type)
                                Body(detail)
                            }
                        }
                    }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { share = !share },
                    verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(share, onCheckedChange = null)
                    Text("Abrir menú de compartir", Modifier.padding(start = 10.dp))
                }
            }
        },
        confirmButton = { TextButton({ export(format, share) }) { Text("Generar archivo") } },
        dismissButton = { TextButton(close) { Text("Cancelar") } })
}

private fun photoCount(count: Int): String = if (count == 1) "1 foto" else "$count fotos"
