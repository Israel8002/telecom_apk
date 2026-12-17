package mx.telecom.evaluacion

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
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

internal enum class Screen { LOADING, PROFILE, HOME, SITE, ROOM, QUESTION, PHOTO, SUMMARY, HISTORY, FILES, ALBUM }

class MainActivity : ComponentActivity() {
    internal lateinit var catalog: Catalog
    internal lateinit var storage: TelecomStorage
    private lateinit var documents: Documents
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
        outState.putString("photoVisit", pendingPhotoId)
        outState.putString("photoReplace", replacePhotoName)
        outState.putString("camera", cameraFile)
        outState.putString("visit", visit?.json()?.toString())
        outState.putBoolean("editing", editingComplete)
        outState.putString("question", questionId)
        outState.putString("screen", screen.name)
        super.onSaveInstanceState(outState)
    }

    internal fun link() = chooseFolder.launch(storage.linkedUri)

    internal fun profile(number: String, name: String, cities: Set<String>) {
        if (!linked || number.isBlank() || name.isBlank() || cities.isEmpty()) {
            error = "Completa la matrícula, el nombre y al menos una ciudad."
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
        update(updated, cleanup = { storage.removeReports(item) }) {
            editingComplete = true
            message = "Evaluación guardada"
            go(Screen.HISTORY)
        }
    }

    internal fun delete(item: Visit) {
        save(register.copy(visits = register.visits.filter { it.id != item.id }),
            cleanup = { storage.removeVisitFiles(item) }) {
            visit = null
            message = "Evaluación eliminada"
            go(Screen.HISTORY)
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
                    val photos = if (original == null) saved.photos + newPhoto
                        else saved.photos.map { if (it == original) newPhoto else it }
                    val updated = saved.copy(photos = photos, modified = System.currentTimeMillis())
                    val next = withVisit(updated)
                    try {
                        storage.save(next)
                    } catch (failure: Exception) {
                        runCatching { storage.removePhoto(saved, newPhoto) }
                        throw failure
                    }
                    if (original != null) runCatching { storage.removePhoto(saved, original) }
                    runCatching { storage.removeReports(saved) }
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
            storage.removeReports(original)
        }) { visit = item.copy(photos = updated.photos) }
    }

    internal fun export(item: Visit?, selection: List<Visit>, format: String, share: Boolean) {
        val snapshot = register.copy(visits = if (item == null) selection else listOf(item))
        perform({
            if (item == null) documents.consolidate(snapshot, format) else documents.visit(snapshot, item, format)
        }) { result ->
            message = "Archivo guardado: ${result.file.name}"
            if (share) {
                val uri = FileProvider.getUriForFile(this, "$packageName.files", result.file)
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = result.mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(result.file.name, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                startActivity(Intent.createChooser(intent, "Compartir archivo Telecom"))
            }
        }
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
