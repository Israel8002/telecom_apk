package mx.telecom.evaluacion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.ImageDecoder
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.net.Uri
import java.io.File
import java.io.OutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.min

internal data class Export(val file: File, val mime: String)

internal fun readImage(context: Context, uri: Uri, limit: Int): Bitmap? = runCatching {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = min(1f, limit.toFloat() / maxOf(info.size.width, info.size.height))
            decoder.setTargetSize((info.size.width * scale).toInt().coerceAtLeast(1),
                (info.size.height * scale).toInt().coerceAtLeast(1))
        }
    } else {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options = BitmapFactory.Options().apply {
            while (maxOf(bounds.outWidth, bounds.outHeight) / inSampleSize.coerceAtLeast(1) > limit * 2) {
                inSampleSize = inSampleSize.coerceAtLeast(1) * 2
            }
        }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }
}.getOrNull()

internal class Documents(
    private val context: Context,
    private val catalog: Catalog,
    private val storage: TelecomStorage
) {
    private val evaluation = EvaluationPdf(context, catalog, storage)

    fun visit(register: Register, visit: Visit, format: String, officials: List<Official>? = null): List<Export> {
        val selected = register.copy(visits = listOf(visit))
        fun report() = export("Reporte_${visit.documentSuffix}.pdf", "application/pdf", "Reportes", visit) {
            evaluation.report(it, visit)
        }
        fun workbook() = export("Evaluacion_${visit.documentSuffix}.xlsx", XLSX, "Evaluaciones", visit) {
            Workbook.write(it, selected, catalog)
        }
        return when (format) {
            "PDF" -> listOf(report())
            "PDF_COMPLETO" -> listOf(complete(visit, requireNotNull(officials) {
                "Captura los destinatarios antes de generar la documentación completa."
            }))
            "Excel" -> listOf(workbook())
            "PDF + Excel" -> listOf(report(), workbook())
            else -> listOf(bundle(selected, visit, officials))
        }
    }

    fun complete(visit: Visit, officials: List<Official>): Export =
        export("Documentacion_Completa_${visit.documentSuffix}.pdf", "application/pdf", "Reportes", visit) {
            evaluation.complete(it, visit, officials)
        }

    fun consolidate(register: Register, format: String): Export = when (format) {
        "PDF" -> export("Informe.pdf", "application/pdf", "Informes") { output ->
            PrintedReport(output).use { report ->
                report.header("Informe de evaluaciones", "Telecom · ${register.visits.size} folios")
                register.visits.forEach { visit ->
                    report.heading("${visit.site} · ${visit.room}")
                    report.paragraph("${visit.id}  /  ${visit.city}  /  ${displayDate(visit.created)}  /  ${visit.status}")
                    val findings = catalog.findings(visit.answers)
                    if (findings.isEmpty()) report.paragraph("Sin hallazgos registrados.")
                    findings.forEach { report.paragraph("${it.question.severity} · ${it.text}") }
                }
            }
        }
        "Excel" -> export("Informe.xlsx", XLSX, "Informes") { Workbook.write(it, register, catalog) }
        else -> bundle(register)
    }

    private fun export(name: String, mime: String, folder: String, visit: Visit? = null, write: (OutputStream) -> Unit): Export {
        val root = File(context.cacheDir, "documentos").apply { mkdirs() }
        val result = File(File(root, UUID.randomUUID().toString()).apply { mkdirs() }, name)
        try {
            result.outputStream().use(write)
            storage.persistExport(folder, result, mime, visit)
            return Export(result, mime)
        } catch (failure: Exception) {
            result.delete()
            throw failure
        }
    }

    private fun bundle(register: Register, visit: Visit? = null, officials: List<Official>? = null): Export {
        val name = visit?.let { "Evaluacion_${it.documentSuffix}.zip" }
            ?: "Telecom-${UUID.randomUUID().toString().take(8)}.zip"
        return export(name, "application/zip", "Exportaciones", visit) { output ->
            val temp = File.createTempFile("telecom-", ".tmp", context.cacheDir)
            try {
                ZipOutputStream(output).use { zip ->
                    temp.outputStream().use { Workbook.write(it, register, catalog) }
                    zip.entry("Telecom_Evaluaciones.xlsx", temp)
                    register.visits.forEach { visit ->
                        temp.outputStream().use { Workbook.write(it, register.copy(visits = listOf(visit)), catalog) }
                        zip.entry("${visit.id}/Evaluacion_${visit.documentSuffix}.xlsx", temp)
                        if (officials != null) {
                            temp.outputStream().use { evaluation.complete(it, visit, officials) }
                            zip.entry("${visit.id}/Documentacion_Completa_${visit.documentSuffix}.pdf", temp)
                        } else {
                            temp.outputStream().use { evaluation.report(it, visit) }
                            zip.entry("${visit.id}/Reporte_${visit.documentSuffix}.pdf", temp)
                        }
                        visit.photos.forEach { photo ->
                            storage.photoUri(visit, photo)?.let { uri ->
                                storage.open(uri).use { input ->
                                    zip.putNextEntry(ZipEntry("${visit.id}/Evidencias/${photo.name}"))
                                    input.copyTo(zip)
                                    zip.closeEntry()
                                }
                            }
                        }
                    }
                }
            } finally {
                temp.delete()
            }
        }

    }

    private fun ZipOutputStream.entry(name: String, file: File) {
        putNextEntry(ZipEntry(name))
        file.inputStream().use { it.copyTo(this) }
        closeEntry()
    }

}

private class PrintedReport(
    private val output: OutputStream,
    private val width: Int = 612,
    private val height: Int = 792,
    private val margin: Int = 40
) : AutoCloseable {
    private val pdf = PdfDocument()
    private val green = Color.rgb(20, 99, 58)
    private val text = Color.rgb(23, 32, 28)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var number = 0
    private var page = newPage()
    private var y = margin.toFloat()
    private val canvas: Canvas get() = page.canvas

    private fun newPage() = pdf.startPage(PdfDocument.PageInfo.Builder(width, height, ++number).create())

    fun nextPage() {
        finishPage()
        page = newPage()
        y = margin.toFloat()
    }

    private fun finishPage() {
        style(9f, false, green)
        canvas.drawText("Telecom  /  $number", margin.toFloat(), (height - 20).toFloat(), paint)
        pdf.finishPage(page)
    }

    private fun ensure(space: Float) {
        if (y + space > height - margin) nextPage()
    }

    private fun style(size: Float, bold: Boolean, color: Int) {
        paint.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        paint.textSize = size
        paint.color = color
    }

    fun header(title: String, subtitle: String) {
        lines(title, 21f, true, green, 24f)
        lines(subtitle, 11f, true, green, 15f)
        y += 8
    }

    fun heading(title: String) {
        ensure(42f)
        y += 8
        lines(title, 12f, true, green, 16f)
    }

    fun paragraph(value: String) = lines(value, 10f, false, text, 14f)

    fun row(label: String, value: String) = lines("$label  ·  $value", 9f, false, text, 12f)

    private fun lines(value: String, size: Float, bold: Boolean, color: Int, lineHeight: Float) {
        value.lines().forEach { paragraph ->
            var remaining = paragraph.trim()
            while (remaining.isNotEmpty()) {
                ensure(lineHeight)
                style(size, bold, color)
                val count = paint.breakText(remaining, true, (width - margin * 2).toFloat(), null).coerceAtLeast(1)
                val end = if (count == remaining.length) count
                    else remaining.lastIndexOf(' ', count).takeIf { it > 0 } ?: count
                canvas.drawText(remaining.substring(0, end), margin.toFloat(), y + size, paint)
                remaining = remaining.substring(end).trimStart()
                y += lineHeight
            }
        }
    }

    fun photo(bitmap: Bitmap) {
        val scale = min((width - margin * 2f) / bitmap.width, 280f / bitmap.height)
        val h = bitmap.height * scale
        ensure(h)
        val rect = RectF(margin.toFloat(), y, margin + bitmap.width * scale, y + h)
        canvas.drawBitmap(bitmap, null, rect, Paint(Paint.FILTER_BITMAP_FLAG))
        y += h + 12
    }

    fun seal(label: String) {
        ensure(74f)
        y += 8
        style(8f, true, green)
        paint.style = Paint.Style.STROKE
        canvas.drawRect(RectF(margin.toFloat(), y, margin + 170f, y + 60f), paint)
        paint.style = Paint.Style.FILL
        canvas.drawText(label, margin + 10f, y + 14f, paint)
        y += 62f
    }

    override fun close() {
        try {
            finishPage()
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }
}
