package mx.telecom.evaluacion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream

internal class EvaluationPdf(
    private val context: Context,
    private val catalog: Catalog,
    private val storage: TelecomStorage
) {
    private val ink = Color.rgb(24, 32, 29)
    private val green = Color.rgb(16, 87, 55)
    private val pale = Color.rgb(231, 241, 235)
    private val line = Color.rgb(197, 210, 203)
    private val width = 540f
    private val margin = 36f
    private val pageBottom = 748f

    fun report(output: OutputStream, visit: Visit) = document(output) { pdf ->
        page(pdf, 1) { canvas -> evaluationPage(canvas, visit) }
        val chunks = visit.photos.chunked(4).ifEmpty { listOf(emptyList()) }
        chunks.forEachIndexed { index, photos ->
            page(pdf, index + 2) { canvas -> photoPage(canvas, visit, photos, index) }
        }
    }

    fun office(output: OutputStream, visit: Visit, officials: List<Official>) {
        Official.validate(officials)
        document(output) { pdf ->
            page(pdf, 1) { canvas ->
                var y = header(canvas, "OFICIO DE EVALUACIÓN DE TELECOMUNICACIONES", visit)
                fun paragraph(value: String, size: Float = 10f, bold: Boolean = false, gap: Float = 6f) {
                    y += text(canvas, value, margin, y, width, size, bold) + gap
                }
                paragraph("OFICIO · ${visit.officeNumber}", 10f, true)
                officials.forEachIndexed { index, official ->
                    paragraph((if (index == 0) "C. " else "Atención: ") + official.name.trim(), 11f, true, 1f)
                    paragraph(official.role, 10f, false, 4f)
                }
                paragraph("Presente", 10f, true, 8f)
                paragraph("Como parte de la evaluación de seguridad, conservación, servicios básicos, cableado y equipos TIC, " +
                    "se revisó el cuarto de telecomunicaciones indicado en este oficio.")
                paragraph("Se solicita su intervención para atender los siguientes requerimientos.", 10f, true)
                val findings = catalog.findings(visit.answers).map { "${it.question.severity} · ${it.text}" }
                val notes = observations(visit)
                val requests = findings + listOfNotNull(notes.takeIf { it.isNotBlank() }?.let { "Observaciones: $it" })
                val summary = if (requests.isEmpty()) "Sin requerimientos registrados." else requests.joinToString("\n") { "• $it" }
                val maxHeight = (pageBottom - y - 160f).coerceAtLeast(72f)
                paragraph(fitExcerpt(summary, width, 9f, maxHeight), 9f, false, 9f)
                paragraph("Agradezco su atención y quedo a sus órdenes para cualquier aclaración.", 10f)
                paragraph("ATENTAMENTE", 10f, true)
                paragraph("Instituto Mexicano del Seguro Social", 10f)
                paragraph("Evaluador: ${visit.evaluator}", 10f)
                seal(canvas, (pageBottom - 65).coerceAtLeast(y), 170f)
                text(canvas, "Ccp. Oficina de Infraestructura · Telecomunicaciones · Expediente",
                    margin, pageBottom - 1, width, 8f, false)
                footer(canvas, "Página 1 de 1")
            }
        }
    }

    private fun evaluationPage(canvas: Canvas, visit: Visit) {
        val top = header(canvas, "REPORTE DE EVALUACIÓN", visit)
        val applicable = catalog.visible(visit.answers)
        val groups = catalog.sections.filter { it.id != "observaciones" }.mapNotNull { section ->
            val rows = applicable.filter { it.section == section.id }.map {
                it.title to visit.answers[it.id].orEmpty().ifBlank { "Sin respuesta" }
            }
            rows.takeIf { it.isNotEmpty() }?.let { section.name to it }
        }
        val notes = (catalog.findings(visit.answers).map { "• ${it.text}" } +
            listOfNotNull(observations(visit).takeIf { it.isNotBlank() })).joinToString("\n")
            .ifBlank { "Sin observaciones registradas." }
        val legal = catalog.pdfLayout
        val reference = listOf(legal.getString("legalTitle"), legal.getString("legalText"), legal.optString("legalRef"))
            .filter { it.isNotBlank() }.joinToString("\n")
        val referenceHeight = text(null, reference, 0f, 0f, width, 7.2f, false)
        val tableEnd = pageBottom - referenceHeight - 94f
        val columnWidth = (width - 12f) / 2
        var font = 9.5f
        var split = groups.size / 2
        while (true) {
            val heights = groups.map { groupHeight(it.second, columnWidth, font) }
            split = (0..groups.size).minByOrNull { index ->
                maxOf(heights.take(index).sum(), heights.drop(index).sum())
            } ?: 0
            val required = maxOf(heights.take(split).sum(), heights.drop(split).sum())
            if (required <= tableEnd - top || font <= 5.5f) break
            font -= .25f
        }
        val actualBottom = maxOf(
            column(canvas, margin, top, columnWidth, font, groups.take(split)),
            column(canvas, margin + columnWidth + 12, top, columnWidth, font, groups.drop(split))
        )
        val notesTop = actualBottom + 9
        val noteWidth = width - 183
        text(canvas, "OBSERVACIONES Y HALLAZGOS", margin, notesTop, noteWidth, 9f, true)
        val legalTop = pageBottom - referenceHeight
        val noteHeight = (legalTop - notesTop - 18).coerceAtLeast(20f)
        text(canvas, fitExcerpt(notes, noteWidth, 8f, noteHeight), margin, notesTop + 13f, noteWidth, 8f, false)
        seal(canvas, notesTop, 165f)
        text(canvas, reference, margin, legalTop, width, 7.2f, false)
        footer(canvas, "Evaluación · Página 1")
    }

    private fun groupHeight(rows: List<Pair<String, String>>, w: Float, size: Float): Float =
        size + 8 + rows.sumOf { (cellHeight(it, w, size) + 3f).toDouble() }.toFloat() + 4

    private fun cellHeight(row: Pair<String, String>, w: Float, size: Float): Float =
        maxOf(text(null, row.first, 0f, 0f, w * .61f - 8f, size, true),
            text(null, row.second, 0f, 0f, w * .39f - 8f, size, false))

    private fun column(canvas: Canvas, x: Float, start: Float, w: Float, size: Float,
        groups: List<Pair<String, List<Pair<String, String>>>>): Float {
        var y = start
        groups.forEach { (name, rows) ->
            box(canvas, x, y, w, size + 7, pale)
            text(canvas, name, x + 4, y + 2, w - 8, size, true, green)
            y += size + 8
            rows.forEach { row ->
                text(canvas, row.first, x + 4, y + 1, w * .61f - 8f, size, true)
                text(canvas, row.second, x + w * .61f + 4, y + 1, w * .39f - 8f, size, false)
                y += cellHeight(row, w, size) + 3f
                box(canvas, x, y - 1, w, .4f, line)
            }
            y += 4
        }
        return y
    }

    private fun photoPage(canvas: Canvas, visit: Visit, photos: List<Photo>, sheet: Int) {
        val top = header(canvas, "REPORTE FOTOGRÁFICO", visit)
        if (photos.isEmpty()) text(canvas, "Sin evidencias fotográficas registradas.", margin, top + 12f, width, 12f, false)
        val slotWidth = (width - 16f) / 2
        val slotHeight = (pageBottom - top - 12f) / 2
        photos.forEachIndexed { index, photo ->
            val x = margin + (index % 2) * (slotWidth + 16)
            val y = top + (index / 2) * (slotHeight + 12)
            val imageHeight = slotHeight - 33
            box(canvas, x, y, slotWidth, imageHeight, pale)
            val bitmap = storage.photoUri(visit, photo)?.let { readImage(context, it, 1000) }
            if (bitmap == null) {
                text(canvas, "Archivo fotográfico no disponible", x + 8, y + imageHeight / 2 - 5,
                    slotWidth - 16, 9f, false)
            } else {
                val zoom = minOf(slotWidth / bitmap.width, imageHeight / bitmap.height)
                val left = x + (slotWidth - bitmap.width * zoom) / 2
                val upper = y + (imageHeight - bitmap.height * zoom) / 2
                canvas.drawBitmap(bitmap, null, RectF(left, upper, left + bitmap.width * zoom,
                    upper + bitmap.height * zoom), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            text(canvas, "Foto ${sheet * 4 + index + 1} · ${photo.name}", x, y + imageHeight + 5,
                slotWidth, 8f, true)
        }
        footer(canvas, "Reporte fotográfico · Página ${sheet + 2}")
    }

    private fun header(canvas: Canvas, title: String, visit: Visit): Float {
        box(canvas, margin, 34f, width, 3f, green)
        var y = 44f
        y += text(canvas, title, margin, y, width, 17f, true, green) + 3
        y += text(canvas, "Telecom · Informática  /  Control de Seguridad para Redes de Voz y Datos",
            margin, y, width, 9f, false) + 7
        val column = width / 2 - 4
        val left = "Unidad: ${visit.site} (ID ${visit.siteId})\nCuarto: ${visit.room}\nEvaluador: ${visit.evaluator}"
        val right = "Folio: ${visit.folio}\nReferencia: ${visit.officeNumber}\nFecha: ${visit.createdDisplay}"
        val height = maxOf(text(null, left, 0f, 0f, column - 14, 9f, false),
            text(null, right, 0f, 0f, column - 14, 9f, false))
        box(canvas, margin, y, width, height + 14, pale)
        text(canvas, left, margin + 7, y + 7, column - 14, 9f, false)
        text(canvas, right, margin + width / 2 + 7, y + 7, column - 14, 9f, false)
        return y + height + 23
    }

    private fun observations(visit: Visit): String = catalog.visible(visit.answers)
        .firstOrNull { it.field == "observacionesTexto" }?.let { visit.answers[it.id] }.orEmpty()

    private fun fitExcerpt(value: String, w: Float, size: Float, height: Float): String {
        if (text(null, value, 0f, 0f, w, size, false) <= height) return value
        val end = "… Consultar la evaluación para el texto completo."
        var lower = 0
        var upper = value.length
        while (lower < upper) {
            val mid = (lower + upper + 1) / 2
            val candidate = value.take(mid).trimEnd() + end
            if (text(null, candidate, 0f, 0f, w, size, false) <= height) lower = mid
            else upper = mid - 1
        }
        return value.take(lower).trimEnd() + end
    }

    private fun seal(canvas: Canvas, y: Float, w: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = line; style = Paint.Style.STROKE }
        canvas.drawRect(margin + width - w, y, margin + width, y + 54, paint)
        text(canvas, "SELLO DE LA UNIDAD", margin + width - w + 7, y + 5, w - 14, 8f, true)
    }

    private fun footer(canvas: Canvas, value: String) =
        text(canvas, value, margin, 768f, width, 8f, false, green)

    private fun box(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        canvas.drawRect(x, y, x + w, y + h, Paint().apply { this.color = color })
    }

    private fun text(canvas: Canvas?, value: String, x: Float, y: Float, w: Float, size: Float,
        bold: Boolean, color: Int = ink): Float {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val layout = StaticLayout.Builder.obtain(value, 0, value.length, paint, w.toInt().coerceAtLeast(1))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()
        if (canvas != null) {
            canvas.save()
            canvas.translate(x, y)
            layout.draw(canvas)
            canvas.restore()
        }
        return layout.height.toFloat()
    }

    private inline fun document(output: OutputStream, content: (PdfDocument) -> Unit) {
        val pdf = PdfDocument()
        try {
            content(pdf)
            pdf.writeTo(output)
        } finally {
            pdf.close()
        }
    }

    private inline fun page(pdf: PdfDocument, number: Int, content: (Canvas) -> Unit) {
        val page = pdf.startPage(PdfDocument.PageInfo.Builder(612, 792, number).create())
        try {
            content(page.canvas)
        } finally {
            pdf.finishPage(page)
        }
    }
}
