package mx.telecom.evaluacion

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.AlignmentSpan
import android.text.style.StyleSpan
import java.io.OutputStream

internal class EvaluationPdf(
    private val context: Context,
    private val catalog: Catalog,
    private val storage: TelecomStorage
) {
    private val ink = Color.BLACK
    private val gray = Color.rgb(224, 224, 224)
    private val rule = Color.rgb(105, 105, 105)
    private val margin = 40f
    private val width = 532f
    private val letterMargin = 50f
    private val letterWidth = 512f
    private val centered = Layout.Alignment.ALIGN_CENTER
    private val right = Layout.Alignment.ALIGN_OPPOSITE
    private val legal get() = catalog.pdfLayout

    fun report(output: OutputStream, visit: Visit) = document(output) { pdf ->
        appendReport(pdf, visit, 1)
    }

    fun complete(output: OutputStream, visit: Visit, officials: List<Official>) = document(output) { pdf ->
        val officePages = appendOffice(pdf, visit, officials)
        appendReport(pdf, visit, officePages + 1)
    }

    private fun appendReport(pdf: PdfDocument, visit: Visit, firstPage: Int) {
        page(pdf, firstPage) { canvas -> evaluationPage(canvas, visit) }
        val chunks = visit.photos.chunked(4).ifEmpty { listOf(emptyList()) }
        chunks.forEachIndexed { index, photos ->
            page(pdf, firstPage + index + 1) { canvas -> photoPage(canvas, visit, photos, index) }
        }
    }

    private data class Group(val name: String?, val rows: List<Pair<String, String>>)

    private fun evaluationPage(canvas: Canvas, visit: Visit) {
        val top = evaluationHeader(canvas, visit, false)
        val applicable = catalog.visible(visit.answers)
        val groups = catalog.sections.filter { it.id != "observaciones" }.mapNotNull { section ->
            val rows = applicable.filter { it.section == section.id }.map {
                it.title to visit.answers[it.id].orEmpty().ifBlank { "Sin respuesta" }
            }
            rows.takeIf { it.isNotEmpty() }?.let { section.id to Group(section.name, it) }
        }
        // The reference form continues the infrastructure section in the second column.
        val infrastructure = groups.indexOfFirst { it.first == "infraestructura" }
        val (first, second) = if (infrastructure >= 0) {
            val group = groups[infrastructure].second
            val left = groups.take(infrastructure).map { it.second } +
                Group(group.name, group.rows.take(2))
            val rightGroups = listOfNotNull(group.rows.drop(2).takeIf { it.isNotEmpty() }
                ?.let { Group(null, it) }) + groups.drop(infrastructure + 1).map { it.second }
            left to rightGroups
        } else {
            val split = groups.size / 2
            groups.take(split).map { it.second } to groups.drop(split).map { it.second }
        }
        val gap = 16f
        val columnWidth = (width - gap) / 2
        val reference = legal.getString("legalText") + "\n" + legal.optString("legalRef")
        val referenceHeight = text(null, reference, 0f, 0f, width, 7.2f)
        val referenceTop = 721f - referenceHeight - 10f
        val tableEnd = referenceTop - 132f
        var font = 8.5f
        while (font > 6f && maxOf(columnHeight(first, columnWidth, font),
                columnHeight(second, columnWidth, font)) > tableEnd - top) {
            font -= .25f
        }
        val bottom = maxOf(
            column(canvas, margin, top, columnWidth, font, first),
            column(canvas, margin + columnWidth + gap, top, columnWidth, font, second)
        )
        val notesTop = maxOf(bottom + 5f, tableEnd - 6f)
        val boxTop = notesTop + 13f
        val boxBottom = referenceTop - 7f
        val notesWidth = width * .62f
        val sealWidth = width - notesWidth - 12f
        val notes = (listOfNotNull(observations(visit).takeIf { it.isNotBlank() }) +
            catalog.findings(visit.answers).map { "• ${it.text}" }).joinToString("\n")
            .ifBlank { "Sin observaciones registradas." }
        text(canvas, "OBSERVACIONES", margin, notesTop, notesWidth, 9f, true)
        outline(canvas, margin, boxTop, notesWidth, boxBottom - boxTop, 0.65f)
        text(canvas, fitExcerpt(notes, notesWidth - 10f, 7.5f, boxBottom - boxTop - 10f),
            margin + 5f, boxTop + 5f, notesWidth - 10f, 7.5f)
        val sealX = margin + notesWidth + 12f
        text(canvas, legal.optString("sealLabel", "SELLO DE LA UNIDAD"), sealX, notesTop,
            sealWidth, 8.5f)
        outline(canvas, sealX, boxTop, sealWidth, boxBottom - boxTop, .6f, dashed = true)
        text(canvas, visit.createdDisplay, sealX + 4f, boxBottom - 14f, sealWidth - 8f,
            8f, alignment = centered)
        text(canvas, legal.getString("legalTitle"), margin, referenceTop, width, 8f, true)
        text(canvas, reference, margin, referenceTop + 10f, width, 7.2f)
    }

    private fun evaluationHeader(canvas: Canvas, visit: Visit, photo: Boolean): Float {
        val title = if (photo) "REPORTE FOTOGRÁFICO" else legal.getString("title")
        text(canvas, title, margin, 23f, width, 19f, true, centered)
        text(canvas, legal.getString("subtitle"), margin, 49f, width, 12f, true, centered)
        text(canvas, legal.getString("focus"), margin, 66f, width, 10f, true, centered)
        line(canvas, margin, 97f, margin + width, 97f, .75f, ink)
        val columnWidth = width / 2
        val left = if (photo) listOf(
            "Unidad: " to "${visit.site} (ID ${visit.siteId})", "Cuarto: " to visit.room,
            "Fecha: " to visit.createdDisplay
        ) else listOf(
            "Unidad: " to "${visit.site} (ID ${visit.siteId})",
            "Evaluador: " to visit.evaluator
        )
        val other = if (photo) listOf(
            "Evaluador: " to visit.evaluator, "Folio Evaluación: " to visit.officeNumber
        ) else listOf("Cuarto: " to visit.room, "Folio Evaluación: " to visit.officeNumber)
        var y = 103f
        for (index in left.indices) {
            val a = left[index].let { field(it.first, it.second) }
            val b = other.getOrNull(index)?.let { field(it.first, it.second) } ?: ""
            y += maxOf(text(canvas, a, margin, y, columnWidth - 8f, 9f),
                text(canvas, b, margin + columnWidth, y, columnWidth, 9f)) + 4f
        }
        y += 9f
        line(canvas, margin, y, margin + width, y, .75f, ink)
        return y + if (photo) 16f else 10f
    }

    private fun field(label: String, value: String): CharSequence =
        SpannableString(label + value).apply {
            setSpan(StyleSpan(Typeface.BOLD), 0, label.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }

    private fun rowHeight(row: Pair<String, String>, w: Float, size: Float): Float =
        maxOf(size * 1.46f,
            text(null, row.first, 0f, 0f, w * .64f - 4f, size) + 2f,
            text(null, row.second, 0f, 0f, w * .36f, size) + 2f)

    private fun columnHeight(groups: List<Group>, w: Float, size: Float): Float =
        groups.sumOf { group ->
            ((if (group.name != null) size + 6f else 0f) +
                group.rows.sumOf { rowHeight(it, w, size).toDouble() }.toFloat() + 8f).toDouble()
        }.toFloat()

    private fun column(canvas: Canvas, x: Float, start: Float, w: Float, size: Float,
        groups: List<Group>): Float {
        var y = start
        groups.forEach { group ->
            group.name?.let { name ->
                box(canvas, x, y, w, size + 6f, gray)
                text(canvas, name, x + 4f, y + 2f, w - 8f, size + .5f, true)
                y += size + 6f
            }
            group.rows.forEach { row ->
                val height = rowHeight(row, w, size)
                text(canvas, row.first, x, y + 1f, w * .64f - 4f, size)
                text(canvas, row.second, x + w * .64f, y + 1f, w * .36f, size,
                    alignment = right)
                y += height
                line(canvas, x, y, x + w, y, .4f, rule)
            }
            y += 8f
        }
        return y
    }

    private fun photoPage(canvas: Canvas, visit: Visit, photos: List<Photo>, sheet: Int) {
        val top = evaluationHeader(canvas, visit, true)
        if (photos.isEmpty()) {
            text(canvas, "Sin evidencias fotográficas registradas.", margin, top + 12f, width, 11f)
        }
        val slotWidth = 240f
        val horizontalGap = width - slotWidth * 2
        val imageHeight = minOf(180f, (715f - top - 70f) / 2)
        val slotHeight = imageHeight + 40f
        photos.forEachIndexed { index, photo ->
            val x = margin + (index % 2) * (slotWidth + horizontalGap)
            val y = top + (index / 2) * slotHeight
            val bitmap = storage.photoUri(visit, photo)?.let { readImage(context, it, 1000) }
            if (bitmap == null) {
                text(canvas, "Archivo fotográfico no disponible", x + 8f, y + imageHeight / 2 - 5f,
                    slotWidth - 16f, 9f, alignment = centered)
            } else {
                try {
                    val zoom = minOf(slotWidth / bitmap.width, imageHeight / bitmap.height)
                    val left = x + (slotWidth - bitmap.width * zoom) / 2
                    val upper = y + (imageHeight - bitmap.height * zoom) / 2
                    canvas.drawBitmap(bitmap, null, RectF(left, upper, left + bitmap.width * zoom,
                        upper + bitmap.height * zoom), Paint(Paint.FILTER_BITMAP_FLAG))
                } finally {
                    bitmap.recycle()
                }
            }
            outline(canvas, x, y, slotWidth, imageHeight, .5f, color = Color.LTGRAY)
            text(canvas, visit.photoLabel(photo, sheet * 4 + index), x,
                y + imageHeight + 6f, slotWidth, 8f, alignment = centered)
        }
    }

    private data class OfficeText(
        val layout: StaticLayout, val from: Int, val until: Int, val x: Float, val y: Float
    ) {
        fun draw(canvas: Canvas) {
            val offset = layout.getLineTop(from)
            val height = layout.getLineTop(until) - offset
            canvas.save()
            canvas.clipRect(x, y, x + layout.width, y + height)
            canvas.translate(x, y - offset)
            layout.draw(canvas)
            canvas.restore()
        }
    }

    private data class OfficePage(val texts: MutableList<OfficeText> = mutableListOf(),
        var signatureY: Float? = null)

    private fun appendOffice(pdf: PdfDocument, visit: Visit, officials: List<Official>): Int {
        Official.validate(officials)
        val start = 123f
        val bottom = 740f
        val signatureHeight = 158f
        val size = 9.2f
        val pages = mutableListOf(OfficePage())
        var y = start
        fun newPage() {
            pages += OfficePage()
            y = start
        }
        fun place(text: StaticLayout, x: Float, top: Float, from: Int = 0, until: Int = text.lineCount) {
            pages.last().texts += OfficeText(text, from, until, x, top)
        }
        fun full(text: StaticLayout) {
            var first = 0
            while (first < text.lineCount) {
                val offset = text.getLineTop(first)
                var end = first
                while (end < text.lineCount && y + text.getLineTop(end + 1) - offset <= bottom) end++
                if (end == first) {
                    newPage()
                    continue
                }
                place(text, letterMargin, y, first, end)
                y += text.getLineTop(end) - offset
                first = end
                if (first < text.lineCount) newPage()
            }
        }

        full(layout(officeIntro(visit, officials), letterWidth, size, false))
        val columnGap = 16f
        val columnWidth = (letterWidth - columnGap) / 2
        val findings = catalog.findings(visit.answers).map { layout("• ${it.text}", columnWidth, size, false) }
        var first = 0
        while (first < findings.size) {
            val available = bottom - y
            val remaining = findings.drop(first)
            val heights = remaining.map { it.height + 2f }
            val total = heights.sum()
            val split = (1..remaining.size).minByOrNull { index ->
                maxOf(heights.take(index).sum(), total - heights.take(index).sum())
            } ?: 1
            val balanced = maxOf(heights.take(split).sum(), heights.drop(split).sum()) <= available
            val limit = if (balanced) first + split else findings.size
            var index = first
            var leftY = y
            while (index < limit && leftY + findings[index].height + 2f <= bottom) {
                place(findings[index], letterMargin, leftY)
                leftY += findings[index++].height + 2f
            }
            var rightY = y
            while (index < findings.size && rightY + findings[index].height + 2f <= bottom) {
                place(findings[index], letterMargin + columnWidth + columnGap, rightY)
                rightY += findings[index++].height + 2f
            }
            if (index == first) {
                newPage()
                continue
            }
            first = index
            y = maxOf(leftY, rightY) + 9f
            if (first < findings.size) newPage()
        }
        val notes = observations(visit)
        if (notes.isNotBlank()) {
            full(layout(field("Observaciones: ", notes), letterWidth, size, false))
            y += 9f
        }
        val closing = layout("No omito mencionar que " +
            legal.getString("legalText").replaceFirstChar { it.lowercase() } +
            "\n\nLe agradezco de antemano su atención y quedo a sus órdenes para cualquier aclaración.",
            letterWidth, size, false)
        if (y + closing.height + signatureHeight > bottom) newPage()
        full(closing)
        pages.last().signatureY = maxOf(y + 24f, 430f)

        pages.forEachIndexed { index, sheet ->
            page(pdf, index + 1) { canvas ->
                officeHeader(canvas, visit)
                sheet.texts.forEach { it.draw(canvas) }
                sheet.signatureY?.let { signature(canvas, visit, it) }
                text(canvas, "Oficio · Página ${index + 1} de ${pages.size}", letterMargin, 752f,
                    letterWidth, 8f, alignment = right)
            }
        }
        return pages.size
    }

    private fun officeIntro(visit: Visit, officials: List<Official>): CharSequence {
        val body = SpannableStringBuilder()
        fun paragraph(value: String, bold: Boolean = false, alignRight: Boolean = false,
            spaceAfter: Boolean = true) {
            val start = body.length
            body.append(value).append('\n')
            if (bold) body.setSpan(StyleSpan(Typeface.BOLD), start, body.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (alignRight) body.setSpan(AlignmentSpan.Standard(right), start, body.length,
                Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (spaceAfter) body.append('\n')
        }
        officials.forEachIndexed { index, official ->
            paragraph((if (index == 0) "C. " else "Atención: ") + official.name.trim(),
                bold = true, alignRight = index > 0, spaceAfter = false)
            val role = when (official.role) {
                "Director(a)" -> "Director(a) de la Unidad"
                "Administrador(a)" -> "Administrador(a) del Sitio"
                else -> official.role
            }
            paragraph(role, alignRight = index > 0)
        }
        paragraph("Presente", true)
        paragraph("Con el propósito de dar cumplimiento al proceso de Administración de la Seguridad " +
            "de la Información y de los criterios y controles publicados en la Norma de Seguridad " +
            "Informática (ASI ACT 00), recientemente el personal de la Coordinación de Informática " +
            "evaluó el cumplimiento de los Criterios de Seguridad, Conservación, Servicios Básicos, " +
            "Cableado y Mantenimiento de Equipos TICs en los cuartos de comunicaciones, principal " +
            "(MDF) y secundarios (IDFs), instalados en Unidades de la Delegación.")
        paragraph("Como resultado de esta evaluación se determinaron los siguientes requerimientos, " +
            "para los cuales pido su amable intervención a fin de que sean reparados y/o adquiridos " +
            "e instalados, según lo que corresponda:")
        paragraph("UNIDAD: ${visit.site}", true, spaceAfter = false)
        return body
    }

    private fun officeHeader(canvas: Canvas, visit: Visit) {
        text(canvas, "OFICIO DE EVALUACIÓN DE TELECOMUNICACIONES", letterMargin, 40f,
            letterWidth, 12f, true, centered)
        text(canvas, legal.getString("focus"), letterMargin, 57f, letterWidth, 9f, true, centered)
        line(canvas, letterMargin, 90f, letterMargin + letterWidth, 90f, .75f, ink)
        text(canvas, "OFICIO: ${visit.officeNumber}", letterMargin, 99f, letterWidth / 2, 9f, true)
        text(canvas, "FECHA: ${visit.createdDisplay}", letterMargin + letterWidth / 2, 99f,
            letterWidth / 2, 9f, true, right)
    }

    private fun signature(canvas: Canvas, visit: Visit, y: Float) {
        text(canvas, "ATENTAMENTE", letterMargin, y, 300f, 9f, true)
        val institution = SpannableString("\"Instituto Mexicano del Seguro Social\"").apply {
            setSpan(StyleSpan(Typeface.ITALIC), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        text(canvas, institution, letterMargin, y + 13f, 300f, 9f)
        line(canvas, letterMargin, y + 64f, letterMargin + 180f, y + 64f, .65f, ink)
        text(canvas, field("Evaluador: ", visit.evaluator), letterMargin, y + 69f, 302f, 9f)
        val sealX = letterMargin + 320f
        outline(canvas, sealX, y + 1f, 140f, 76f, .6f, dashed = true)
        text(canvas, legal.optString("sealLabel", "SELLO DE LA UNIDAD"), sealX, y + 34f,
            140f, 8f, alignment = centered)
        val copy = SpannableString("Ccp. Jefe de Oficina de Infraestructura Coordinación de Informática\n" +
            "Ccp. Telecomunicaciones Oficina de Infraestructura\nCcp. Expediente").apply {
            setSpan(StyleSpan(Typeface.ITALIC), 0, length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        text(canvas, copy, letterMargin, y + 101f, letterWidth, 7f)
    }

    private fun observations(visit: Visit): String = catalog.visible(visit.answers)
        .firstOrNull { it.field == "observacionesTexto" }?.let { visit.answers[it.id] }.orEmpty()

    private fun fitExcerpt(value: String, w: Float, size: Float, height: Float): String {
        if (text(null, value, 0f, 0f, w, size) <= height) return value
        val end = "… Consultar la evaluación para el texto completo."
        var lower = 0
        var upper = value.length
        while (lower < upper) {
            val mid = (lower + upper + 1) / 2
            val candidate = value.take(mid).trimEnd() + end
            if (text(null, candidate, 0f, 0f, w, size) <= height) lower = mid
            else upper = mid - 1
        }
        return value.take(lower).trimEnd() + end
    }

    private fun line(canvas: Canvas, x: Float, y: Float, x2: Float, y2: Float,
        thickness: Float, color: Int) {
        canvas.drawLine(x, y, x2, y2, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = thickness
        })
    }

    private fun outline(canvas: Canvas, x: Float, y: Float, w: Float, h: Float,
        thickness: Float, dashed: Boolean = false, color: Int = rule) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = thickness
        }
        if (dashed) {
            paint.pathEffect = DashPathEffect(floatArrayOf(3f, 3f), 0f)
            canvas.drawLine(x, y, x + w, y, paint)
            canvas.drawLine(x, y + h, x + w, y + h, paint)
            canvas.drawLine(x, y, x, y + h, paint)
            canvas.drawLine(x + w, y, x + w, y + h, paint)
        } else {
            canvas.drawRect(x, y, x + w, y + h, paint)
        }
    }

    private fun box(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        canvas.drawRect(x, y, x + w, y + h, Paint().apply { this.color = color })
    }

    private fun layout(value: CharSequence, w: Float, size: Float, bold: Boolean,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            textSize = size
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        return StaticLayout.Builder.obtain(value, 0, value.length, paint, w.toInt().coerceAtLeast(1))
            .setAlignment(alignment).setIncludePad(false).build()
    }

    private fun text(canvas: Canvas?, value: CharSequence, x: Float, y: Float, w: Float, size: Float,
        bold: Boolean = false, alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL): Float {
        val layout = layout(value, w, size, bold, alignment)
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
