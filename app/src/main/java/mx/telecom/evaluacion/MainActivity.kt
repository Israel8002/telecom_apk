package mx.telecom.evaluacion

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal enum class Screen { LOADING, PROFILE, HOME, SITE, ROOM, QUESTION, PHOTO, SUMMARY, HISTORY, FILES, FILES_UNITS, UNIT_FILES, ALBUM, ALBUM_UNIT }

class MainActivity : ComponentActivity() {
    internal lateinit var catalog: Catalog
    internal lateinit var storage: TelecomStorage
    private lateinit var documents: Documents
    private val updates by lazy { ReleaseCheck(this) }
    private var releaseCheck: kotlinx.coroutines.Job? = null
    internal var availableRelease by mutableStateOf<AvailableRelease?>(null)
        private set
    internal var selectedUnit by mutableStateOf<Int?>(null)
        private set
    internal var previewPdf by mutableStateOf<StoredFile?>(null)
    internal var pendingShareExports by mutableStateOf<List<Export>?>(null)
        private set
    internal var filesRevision by mutableStateOf(0)
        private set
    internal val appVersion: String
        get() = runCatching { packageManager.getPackageInfo(packageName, 0).versionName.orEmpty() }.getOrDefault("")
    private var pendingInstall: File? = null
    private val installerSettings = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val file = pendingInstall
        pendingInstall = null
        if (file != null && packageManager.canRequestPackageInstalls()) openInstaller(file)
    }
    internal var register by mutableStateOf(Register())
        private set
    internal var screen by mutableStateOf(Screen.LOADING)
        private set
    internal var busy by mutableStateOf(false)
        private set
    internal var message by mutableStateOf("")
    internal var error by mutableStateOf("")
        private set
    internal var linked by mutableStateOf(false)
        private set
    internal var site by mutableStateOf<Site?>(null)
        private set
    internal var visit by mutableStateOf<Visit?>(null)
        private set
    internal var questionId by mutableStateOf("")
        private set
    internal var editingComplete by mutableStateOf(false)
        private set
    internal val isDemo get() = packageName.endsWith(".demo")
    private var pendingPhotoId: String? = null
    private var replacePhotoName: String? = null
    private var cameraFile: String? = null

    private val chooseFolder = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) perform({ storage.link(uri) }) {
            register = it
            linked = true
            go(if (it.profile == null) Screen.PROFILE else Screen.HOME)
        }
    }
    private val chooseImage = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        acceptImage(uri)
    }
    private val takeImage = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = cameraFile?.let(::File)
        val uri = file?.let { FileProvider.getUriForFile(this, "$packageName.files", it) }
        acceptImage(uri.takeIf { success }, file)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        catalog = try {
            Catalog(this)
        } catch (_: Exception) {
            setContent { TelecomTheme { MissingCatalog() } }
            return
        }
        storage = TelecomStorage(this, catalog)
        documents = Documents(this, catalog, storage)
        selectedUnit = savedInstanceState?.getString("filesUnit")?.toIntOrNull()
        pendingInstall = savedInstanceState?.getString("installerFile")?.let(::File)
        pendingPhotoId = savedInstanceState?.getString("photoVisit")
        replacePhotoName = savedInstanceState?.getString("photoReplace")
        cameraFile = savedInstanceState?.getString("camera")
        setContent { TelecomTheme { TelecomApp(this) } }
        perform({ storage.load() }, onFailure = { go(Screen.PROFILE, clearError = false) }) { data ->
            register = data
            linked = storage.linkedUri != null
            val restored = savedInstanceState?.getString("visit")?.let {
                runCatching { Visit.read(org.json.JSONObject(it)) }.getOrNull()
            }?.takeIf { candidate -> data.visits.any { it.id == candidate.id } }
            if (restored != null) {
                visit = restored
                editingComplete = savedInstanceState.getBoolean("editing")
                questionId = savedInstanceState.getString("question").orEmpty()
                go(Screen.valueOf(savedInstanceState.getString("screen") ?: Screen.HOME.name))
            } else {
                go(if (data.profile == null) Screen.PROFILE else Screen.HOME)
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("filesUnit", selectedUnit?.toString())
        outState.putString("installerFile", pendingInstall?.absolutePath)
        outState.putString("photoVisit", pendingPhotoId)
        outState.putString("photoReplace", replacePhotoName)
        outState.putString("camera", cameraFile)
        outState.putString("visit", visit?.json()?.toString())
        outState.putBoolean("editing", editingComplete)
        outState.putString("question", questionId)
        outState.putString("screen", screen.name)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        if (::catalog.isInitialized && !isDemo) checkForUpdate()
    }

    internal fun checkForUpdate(showStatus: Boolean = false) {
        if (isDemo || releaseCheck?.isActive == true) return
        releaseCheck = lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { updates.latest() }
                availableRelease = result
                if (showStatus && result == null) message = "Telecom está al día."
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (showStatus) message = "No se pudo consultar GitHub. Comprueba la conexión y el acceso."
            }
        }
    }

    internal fun installUpdate() {
        val release = availableRelease ?: return
        perform({ updates.download(release) }) { file ->
            if (packageManager.canRequestPackageInstalls()) openInstaller(file)
            else {
                pendingInstall = file
                installerSettings.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            }
        }
    }

    private fun openInstaller(file: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.files", file)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            message = "Android no pudo abrir el instalador."
        }
    }

    internal fun openUnit(siteId: Int) {
        selectedUnit = siteId
        go(Screen.UNIT_FILES)
    }

    internal fun openAlbumUnit(siteId: Int) {
        selectedUnit = siteId
        go(Screen.ALBUM_UNIT)
    }

    internal fun openLinkedFolder() {
        if (!linked) {
            message = "Vincula una carpeta de Telecom primero."
            return
        }
        perform({ storage.linkedFolderUri() to storage.linkedUri }) { (folderUri, treeUri) ->
            val candidates = listOfNotNull(folderUri, treeUri).distinct()
            for (uri in candidates) {
                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (runCatching { startActivity(viewIntent) }.isSuccess) return@perform
            }
            val pickerFallback = treeUri?.let {
                Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).putExtra(DocumentsContract.EXTRA_INITIAL_URI, it)
            }
            if (pickerFallback != null && runCatching { startActivity(pickerFallback) }.isSuccess) return@perform
            message = "No se encontró un administrador de archivos compatible."
        }
    }

    internal fun openUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            message = "No se encontró un navegador compatible para abrir el enlace."
        }
    }

    internal fun link() = chooseFolder.launch(storage.linkedUri)

    internal fun profile(number: String, name: String, cities: Set<String>) {
        if (!linked || number.isBlank() || number.any { it !in '0'..'9' } || name.isBlank() || cities.isEmpty()) {
            error = "Completa la matrícula con números, el nombre y al menos una ciudad."
            return
        }
        save(register.copy(profile = Profile(number.trim(), name.trim(), cities))) { go(Screen.HOME) }
    }

    internal fun go(next: Screen, clearError: Boolean = true) {
        if (clearError) error = ""
        screen = next
    }

    internal fun select(site: Site) {
        this.site = site
        go(Screen.ROOM)
    }

    internal fun start(room: Room) {
        val profile = register.profile ?: return
        val site = site?.takeIf { it.id == room.siteId } ?: return
        val city = catalog.cities.first { it.id == site.cityId }
        val draft = Visit.start(profile, city, site, room)
        save(register.copy(visits = listOf(draft) + register.visits)) { resume(draft) }
    }

    internal fun resume(item: Visit, edit: Boolean = false) {
        visit = item
        editingComplete = item.complete
        val visible = catalog.visible(item.answers)
        questionId = item.step.takeIf { step -> visible.any { it.id == step } }
            ?: visible.firstOrNull { it.error(item.answers[it.id].orEmpty()) != null }?.id
            ?: visible.first().id
        go(when {
            item.complete && !edit -> Screen.SUMMARY
            !item.complete && item.step == "photo" -> Screen.PHOTO
            !item.complete && item.step == "summary" -> Screen.SUMMARY
            else -> Screen.QUESTION
        })
    }

    internal fun answer(question: Question, value: String) {
        val item = visit ?: return
        val answers = item.answers + (question.id to value)
        val visible = catalog.visible(answers).map { it.id }.toSet()
        visit = item.copy(answers = answers.filterKeys { it in visible })
        error = ""
    }

    internal fun shift(direction: Int) {
        val item = visit ?: return
        val questions = catalog.visible(item.answers)
        val index = questions.indexOfFirst { it.id == questionId }
        if (index < 0) return
        val current = questions[index]
        if (direction > 0) {
            current.error(item.answers[current.id].orEmpty())?.let {
                error = it
                return
            }
        }
        val next = questions.getOrNull(index + direction)
        when {
            next != null -> advance(next.id, Screen.QUESTION)
            direction > 0 -> advance("photo", Screen.PHOTO)
            else -> leaveDraft()
        }
    }

    internal fun lastQuestion() {
        val item = visit ?: return
        advance(catalog.visible(item.answers).last().id, Screen.QUESTION)
    }

    internal fun review() = advance("summary", Screen.SUMMARY)

    internal fun editQuestion(question: Question) {
        if (visit?.complete == true && visit?.id != null) editingComplete = true
        advance(question.id, Screen.QUESTION)
    }

    private fun advance(step: String, destination: Screen) {
        val updated = visit?.copy(step = step, modified = System.currentTimeMillis()) ?: return
        val next = {
            visit = updated
            if (destination == Screen.QUESTION) questionId = step
            go(destination)
        }
        if (editingComplete) next() else update(updated, next = next)
    }

    internal fun leaveDraft() {
        val item = visit ?: return go(Screen.HOME)
        if (editingComplete) {
            visit = null
            go(Screen.HISTORY)
            return
        }
        val step = when (screen) {
            Screen.QUESTION -> questionId
            Screen.PHOTO -> "photo"
            Screen.SUMMARY -> "summary"
            else -> item.step
        }
        update(item.copy(step = step, modified = System.currentTimeMillis())) {
            message = "Borrador guardado"
            go(Screen.HOME)
        }
    }

    internal fun finalizeVisit() {
        val item = visit ?: return
        val visible = catalog.visible(item.answers)
        val invalid = visible.firstOrNull { it.error(item.answers[it.id].orEmpty()) != null }
        if (invalid != null) {
            advance(invalid.id, Screen.QUESTION)
            return
        }
        val accepted = visible.map { it.id }.toSet()
        val updated = item.copy(answers = item.answers.filterKeys { it in accepted }, complete = true,
            step = "", modified = System.currentTimeMillis())
        update(updated) {
            editingComplete = true
            message = if (item.complete) "Edición guardada" else "Evaluación guardada"
            go(Screen.SUMMARY)
        }
    }

    internal fun delete(item: Visit, returnTo: Screen = Screen.HISTORY) {
        save(register.copy(visits = register.visits.filter { it.id != item.id }),
            cleanup = { storage.removeVisitFiles(item) }) {
            if (visit?.id == item.id) visit = null
            message = "Evaluación eliminada"
            go(returnTo)
        }
    }

    internal fun photo(camera: Boolean, replacing: Photo? = null) {
        val item = visit ?: return
        pendingPhotoId = item.id
        replacePhotoName = replacing?.name
        try {
            if (camera) {
                val dir = File(cacheDir, "camara").apply { mkdirs() }
                val file = File.createTempFile("telecom-", ".jpg", dir)
                cameraFile = file.absolutePath
                takeImage.launch(FileProvider.getUriForFile(this, "$packageName.files", file))
            } else chooseImage.launch("image/*")
        } catch (_: Exception) {
            cameraFile?.let { File(it).delete() }
            cameraFile = null
            pendingPhotoId = null
            replacePhotoName = null
            error = "No se pudo abrir el selector de imágenes."
        }
    }

    private fun acceptImage(uri: Uri?, file: File? = null) {
        val id = pendingPhotoId
        val replacement = replacePhotoName
        pendingPhotoId = null
        replacePhotoName = null
        cameraFile = null
        if (uri == null || id == null) {
            file?.delete()
            return
        }
        lifecycleScope.launch {
            // The picker can return while the Activity is restoring its register.
            while (busy) kotlinx.coroutines.delay(30)
            val saved = register.visits.find { it.id == id }
            if (saved == null) {
                file?.delete()
                return@launch
            }
            val original = saved.photos.firstOrNull { it.name == replacement }
            perform({
                try {
                    val newPhoto = storage.addPhoto(saved, uri)
                    val photos = saved.photos.filterNot { it == original } + newPhoto
                    val updated = saved.copy(photos = photos, modified = System.currentTimeMillis())
                    val next = withVisit(updated)
                    try {
                        storage.save(next)
                    } catch (failure: Exception) {
                        runCatching { storage.removePhoto(saved, newPhoto) }
                        throw failure
                    }
                    if (original != null) runCatching { storage.removePhoto(saved, original) }

                    next to updated
                } finally {
                    file?.delete()
                }
            }) { (next, updated) ->
                register = next
                visit = visit?.takeIf { it.id == updated.id }?.copy(photos = updated.photos) ?: visit
                message = "Evidencia guardada"
            }
        }
    }

    internal fun remove(photo: Photo) {
        val item = visit ?: return
        val original = register.visits.firstOrNull { it.id == item.id } ?: return
        val updated = original.copy(photos = original.photos - photo, modified = System.currentTimeMillis())
        save(withVisit(updated), cleanup = {
            storage.removePhoto(original, photo)
        }) { visit = item.copy(photos = updated.photos) }
    }

    internal fun export(
        item: Visit?,
        selection: List<Visit>,
        format: String,
        share: Boolean,
        officials: List<Official>? = null,
        askShare: Boolean = false
    ) {
        val snapshot = register.copy(visits = if (item == null) selection else listOf(item))
        perform({
            if (item == null) listOf(documents.consolidate(snapshot, format))
            else documents.visit(snapshot, item, format, officials)
        }, onFailure = { filesRevision++ }) { result ->
            filesRevision++
            message = if (result.size == 1) "Archivo guardado: ${result.first().file.name}"
                else "${result.size} archivos guardados"
            when {
                share -> shareFiles(result)
                askShare -> pendingShareExports = result
            }
        }
    }

    internal fun clearPendingShareExports() {
        pendingShareExports = null
    }

    internal fun sharePendingExports() {
        val files = pendingShareExports ?: return
        pendingShareExports = null
        shareFiles(files)
    }

    internal fun generateDocumentation(visit: Visit, officials: List<Official>) =
        perform({ documents.complete(visit, officials) }) { result ->
            filesRevision++
            message = "Documentación completa guardada"
            val uri = FileProvider.getUriForFile(this, "$packageName.files", result.file)
            previewPdf = StoredFile(result.file.name, uri, result.mime, System.currentTimeMillis())
        }

    internal fun openFile(file: StoredFile) {
        if (file.mime == "application/pdf") previewPdf = file else openExternal(file)
    }

    internal fun openExternal(file: StoredFile) {
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(file.uri, file.mime).apply {
            clipData = ClipData.newRawUri(file.name, file.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivity(intent)
        } catch (_: android.content.ActivityNotFoundException) {
            message = "Instala una app compatible para abrir este archivo."
        }
    }

    internal fun sharePdf(file: StoredFile, email: Boolean): String? {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = file.mime
            putExtra(Intent.EXTRA_STREAM, file.uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name.substringBeforeLast('.'))
            clipData = ClipData.newRawUri(file.name, file.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (!email) {
            for (target in listOf("com.whatsapp", "com.whatsapp.w4b")) {
                try {
                    startActivity(Intent(intent).setPackage(target))
                    return null
                } catch (_: android.content.ActivityNotFoundException) {
                    // Try the other WhatsApp application if installed.
                }
            }
            return "Instala WhatsApp o WhatsApp Business para enviar el PDF."
        }
        val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
        val packages = packageManager.queryIntentActivities(mail, 0)
            .map { it.activityInfo.packageName }.distinct()
        val choices = packages.map { Intent(intent).setPackage(it) }
            .filter { it.resolveActivity(packageManager) != null }
        if (choices.isEmpty()) return "Configura una aplicación de correo electrónico para enviar el PDF."
        return try {
            val chooser = Intent.createChooser(choices.first(), "Enviar PDF por correo")
            chooser.putExtra(Intent.EXTRA_INITIAL_INTENTS, choices.drop(1).toTypedArray())
            startActivity(chooser)
            null
        } catch (_: android.content.ActivityNotFoundException) {
            "No se encontró una aplicación de correo electrónico compatible."
        }
    }

    internal fun printPdf(file: StoredFile): String? = try {
        val printer = getSystemService(android.print.PrintManager::class.java)
            ?: error("El servicio de impresión de Android no está disponible.")
        printer.print(file.name, PdfPrintAdapter(this, file),
            android.print.PrintAttributes.Builder()
                .setMediaSize(android.print.PrintAttributes.MediaSize.NA_LETTER)
                .setColorMode(android.print.PrintAttributes.COLOR_MODE_COLOR)
                .setMinMargins(android.print.PrintAttributes.Margins.NO_MARGINS).build())
        null
    } catch (failure: Exception) {
        failure.message ?: "No se pudo abrir la impresión."
    }

    private fun shareFiles(results: List<Export>) {
        val uris = ArrayList(results.map { FileProvider.getUriForFile(this, "$packageName.files", it.file) })
        val first = results.first()
        val intent = Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE).apply {
            type = if (uris.size == 1) first.mime else "*/*"
            if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.first())
            else putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            clipData = ClipData.newRawUri(first.file.name, uris.first()).apply {
                uris.drop(1).forEach { addItem(ClipData.Item(it)) }
            }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, "Compartir archivos Telecom"))
    }

    private fun withVisit(updated: Visit): Register =
        register.copy(visits = register.visits.map { if (it.id == updated.id) updated else it })

    private fun update(updated: Visit, cleanup: () -> Unit = {}, next: () -> Unit) =
        save(withVisit(updated), cleanup) {
            visit = updated
            next()
        }

    private fun save(next: Register, cleanup: () -> Unit = {}, onSaved: () -> Unit) =
        perform({
            storage.save(next)
            runCatching(cleanup).isSuccess
        }) { cleaned ->
            register = next
            onSaved()
            if (!cleaned) message = "Registro guardado. Algunos archivos anteriores siguen en la carpeta."
        }

    private fun <T> perform(work: () -> T, onFailure: () -> Unit = {}, done: (T) -> Unit) {
        if (busy) return
        busy = true
        error = ""
        lifecycleScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { work() }
                busy = false
                done(result)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                busy = false
                error = failure.message ?: "No se pudo completar la operación."
                onFailure()
            } finally {
                busy = false
            }
        }
    }
}
