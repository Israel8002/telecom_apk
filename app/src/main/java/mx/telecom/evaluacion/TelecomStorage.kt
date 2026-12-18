package mx.telecom.evaluacion

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class StoredFile(val name: String, val uri: Uri, val mime: String, val time: Long)

internal class TelecomStorage(private val context: Context, private val catalog: Catalog) {
    private val resolver = context.contentResolver
    private val settings = context.getSharedPreferences("telecom", Context.MODE_PRIVATE)
    val linkedUri: Uri? get() = settings.getString("folder", null)?.let(Uri::parse)

    fun linkedFolderUri(): Uri? {
        val tree = linkedUri ?: return null
        return runCatching { root(tree).uri }.getOrNull() ?: tree
    }
    private val main = "Telecom_Evaluaciones.xlsx"
    private val previous = "Telecom_Anterior.xlsx"
    private val staged = "Telecom_Temporal.xlsx"
    private val folders = listOf("Evaluaciones", "Reportes", "Informes", "Exportaciones", "Evidencias", "Unidades")

    fun link(uri: Uri): Register {
        val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(uri, access)
        val prior = linkedUri
        try {
            val root = root(uri)
            val register = read(root)
            folders.forEach { directory(root, it) }
            check(settings.edit().putString("folder", uri.toString()).commit())
            if (prior != null && prior != uri) runCatching { resolver.releasePersistableUriPermission(prior, access) }
            return register
        } catch (failure: Exception) {
            if (prior != uri) runCatching { resolver.releasePersistableUriPermission(uri, access) }
            throw failure
        }
    }

    fun load(): Register = linkedUri?.let { read(root(it)) } ?: Register()

    private fun root(uri: Uri = requireNotNull(linkedUri) { "Vincula una carpeta de Telecom." }): DocumentFile {
        val selected = DocumentFile.fromTreeUri(context, uri)
            ?.takeIf { it.isDirectory && it.canRead() && it.canWrite() }
            ?: throw IOException("La carpeta seleccionada no está disponible.")
        return directory(selected, "telecom_docs")
    }

    private fun directory(parent: DocumentFile, name: String): DocumentFile {
        val existing = parent.findFile(name)
        if (existing != null) return existing.takeIf { it.isDirectory }
            ?: throw IOException("Ya existe un archivo llamado $name.")
        return parent.createDirectory(name) ?: throw IOException("No se pudo crear $name.")
    }

    private fun read(root: DocumentFile): Register {
        val candidates = listOfNotNull(root.findFile(main), root.findFile(previous), root.findFile(staged))
        if (candidates.isEmpty()) return Register()
        candidates.forEach { candidate ->
            runCatching { open(candidate.uri).use(Workbook::read) }.getOrNull()?.let { return it }
        }
        throw IOException("No se pudo recuperar el Excel de Telecom en esta carpeta.")
    }

    fun save(register: Register) {
        val root = root()
        val current = root.findFile(main)
        val backup = root.findFile(previous)
        val unfinished = root.findFile(staged)
        val currentValid = current?.let(::isWorkbook) == true
        val backupValid = backup?.let(::isWorkbook) == true
        if (!currentValid && !backupValid && unfinished?.let(::isWorkbook) == true) {
            if (current != null) check(current.delete()) { "No se pudo retirar el libro dañado." }
            check(unfinished.renameTo(main)) { "No se pudo recuperar el libro temporal." }
            return save(register)
        }
        unfinished?.let { check(it.delete()) { "No se pudo renovar el archivo temporal." } }
        val temp = create(root, XLSX, staged)
        try {
            output(temp.uri).use { Workbook.write(it, register, catalog) }
            val checked = open(temp.uri).use(Workbook::read)
            check(checked == register) { "El libro nuevo no pasó la verificación." }
        } catch (failure: Exception) {
            runCatching { temp.delete() }
            throw failure
        }

        if (currentValid) {
            backup?.let { check(it.delete()) { "No se pudo renovar el respaldo anterior." } }
            check(current.renameTo(previous)) { "No se pudo conservar el libro anterior." }
        } else if (current != null) {
            check(current.delete()) { "No se pudo retirar el libro dañado." }
        }
        if (!temp.renameTo(main)) {
            root.findFile(previous)?.renameTo(main)
            throw IOException("No se pudo sustituir el libro. El registro anterior sigue disponible.")
        }
    }

    private fun isWorkbook(file: DocumentFile): Boolean =
        runCatching { open(file.uri).use(Workbook::read) }.isSuccess

    fun addPhoto(visit: Visit, source: Uri): Photo {
        val mime = resolver.getType(source)?.takeIf { it.startsWith("image/") } ?: "image/jpeg"
        val extension = when (mime) {
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/heic", "image/heif" -> "heic"
            "image/gif" -> "gif"
            "image/avif" -> "avif"
            else -> "jpg"
        }
        val folder = directory(directory(root(), "Evidencias"), visit.id)
        val largest = visit.photos.mapIndexed { index, photo -> photo.sequence ?: index + 1 }
            .maxOrNull() ?: 0
        val existing = folder.listFiles().mapNotNull {
            Regex("""F(\d{2,})_.*""").matchEntire(it.name.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
        }.maxOrNull() ?: 0
        val name = visit.photoName(maxOf(largest, existing) + 1, System.currentTimeMillis(), extension)
        val file = create(folder, mime, name)
        if (file.name != name) {
            file.delete()
            throw IOException("No se pudo asignar el nombre de la fotografía.")
        }
        try {
            val count = open(source).use { input -> output(file.uri).use { input.copyTo(it) } }
            check(count > 0) { "La fotografía está vacía." }
        } catch (failure: Exception) {
            runCatching { file.delete() }
            throw failure
        }
        return Photo(file.name ?: name, mime)
    }

    fun photoUri(visit: Visit, photo: Photo): Uri? =
        root().findFile("Evidencias")?.findFile(visit.id)?.findFile(photo.name)?.uri

    fun removePhoto(visit: Visit, photo: Photo) {
        root().findFile("Evidencias")?.findFile(visit.id)?.findFile(photo.name)?.delete()
    }

    fun removeVisitFiles(visit: Visit) {
        val root = root()
        root.findFile("Evidencias")?.findFile(visit.id)?.delete()
        unitVisitFolder(root, visit)?.delete()
        removeLegacyReports(visit)
    }

    private fun removeLegacyReports(visit: Visit) {
        val root = root()
        listOf("Evaluaciones" to "xlsx", "Reportes" to "pdf").forEach { (folder, ext) ->
            root.findFile(folder)?.findFile("${visit.id}.$ext")?.delete()
        }
    }

    private fun unitVisitFolder(root: DocumentFile, visit: Visit): DocumentFile? =
        root.findFile("Unidades")?.findFile(visit.unitDirectory)?.findFile(visit.id)

    private fun DocumentFile.record(fallback: Long): StoredFile? {
        val label = name ?: return null
        if (!isFile || label.startsWith("TelecomTemporal-") || label.startsWith("TelecomAnterior-")) return null
        val resolvedMime = when (label.substringAfterLast('.').lowercase()) {
            "pdf" -> "application/pdf"
            "xlsx" -> XLSX
            "zip" -> "application/zip"
            else -> type ?: "application/octet-stream"
        }
        return StoredFile(label, uri, resolvedMime, lastModified().takeIf { it > 0 } ?: fallback)
    }

    fun visitFiles(visit: Visit, includePhotos: Boolean = false): List<StoredFile> {
        val root = root()
        val current = unitVisitFolder(root, visit)?.listFiles().orEmpty()
        val legacy = listOfNotNull(root.findFile("Evaluaciones")?.findFile("${visit.id}.xlsx"),
            root.findFile("Reportes")?.findFile("${visit.id}.pdf"))
        val photos = if (includePhotos) root.findFile("Evidencias")?.findFile(visit.id)?.listFiles().orEmpty()
            else emptyArray()
        return (current.asList() + legacy + photos.asList()).mapNotNull { it.record(visit.created) }
            .sortedWith(compareByDescending<StoredFile> { it.time }.thenBy { it.name })
    }

    fun persistExport(subfolder: String, source: File, mime: String, visit: Visit? = null) {
        val root = root()
        val folder = if (visit == null) directory(root, subfolder) else
            directory(directory(directory(root, "Unidades"), visit.unitDirectory), visit.id)
        val old = folder.findFile(source.name)
        val id = UUID.randomUUID()
        val temporary = create(folder, mime, "TelecomTemporal-$id.${source.extension}")
        var preserved = false
        try {
            source.inputStream().use { input -> output(temporary.uri).use { input.copyTo(it) } }
            if (old != null) {
                check(old.renameTo("TelecomAnterior-$id.${source.extension}")) { "No se pudo reservar el documento anterior." }
                preserved = true
            }
            check(temporary.renameTo(source.name)) { "No se pudo nombrar el documento generado." }
        } catch (failure: Exception) {
            if (preserved) runCatching { old?.renameTo(source.name) }
            runCatching { temporary.delete() }
            throw failure
        }
        if (preserved) runCatching { old?.delete() }
    }

    fun open(uri: Uri) = resolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el archivo.")
    private fun output(uri: Uri) = resolver.openOutputStream(uri, "wt") ?: throw IOException("No se pudo escribir el archivo.")
    private fun create(parent: DocumentFile, mime: String, name: String): DocumentFile =
        parent.createFile(mime, name) ?: throw IOException("No se pudo crear $name.")
}
