package mx.telecom.evaluacion

import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import android.util.Base64

internal const val XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
private const val SHEET_NS = "http://schemas.openxmlformats.org/spreadsheetml/2006/main"
private const val DOC_REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val PACKAGE_REL = "http://schemas.openxmlformats.org/package/2006/relationships"
private const val STATE_PART = "customXml/item1.xml"

internal object Workbook {
    private data class Sheet(val name: String, val headers: List<String>, val rows: Sequence<List<Any>>)
    private data class Time(val value: Long, val zone: String)

    fun write(output: OutputStream, register: Register, catalog: Catalog) {
        val visits = register.visits.sortedByDescending { it.created }.asSequence()
        val sheets = listOf(
            Sheet("Perfil", listOf("Matrícula", "Evaluador", "Ciudad ID", "Ciudad"),
                register.profile?.let { profile -> profile.cities.asSequence().map { id ->
                    listOf(profile.number, profile.name, id, catalog.cities.find { it.id == id }?.name.orEmpty())
                } } ?: emptySequence()),
            Sheet("Evaluaciones", listOf("Folio", "Referencia EVA", "Unidad ID", "Unidad", "Cuarto",
                "Ciudad", "Evaluador", "Matrícula", "Estado", "Fecha de evaluación", "Última modificación",
                "Respuestas capturadas", "Preguntas aplicables", "Hallazgos", "Fotografías", "Observaciones",
                "Identificador interno"), visits.map { visit ->
                val visible = catalog.visible(visit.answers)
                listOf(visit.folio, visit.officeNumber, visit.siteId, visit.site, visit.room, visit.city,
                    visit.evaluator, visit.number, visit.status, Time(visit.created, visit.zoneId),
                    Time(visit.modified, visit.zoneId), visible.count { !visit.answers[it.id].isNullOrBlank() },
                    visible.size, catalog.findings(visit.answers).size, visit.photos.size,
                    notes(visit, visible), visit.id)
            }),
            Sheet("Respuestas", listOf("Folio", "Referencia EVA", "Unidad", "Cuarto", "Sección", "Pregunta ID",
                "Pregunta", "Aplicación", "Respuesta", "Criticidad", "Hallazgo"),
                visits.flatMap { visit ->
                    val visible = catalog.visible(visit.answers).map { it.id }.toSet()
                    catalog.questions.asSequence().map { question ->
                        val active = question.id in visible
                        val answer = visit.answers[question.id].orEmpty()
                        val value: Any = when {
                            !active -> ""
                            question.type == "number" -> answer.toIntOrNull() ?: answer
                            else -> answer
                        }
                        val status = when {
                            !active -> "No aplica"
                            answer.isBlank() -> "Sin respuesta"
                            else -> "Contestada"
                        }
                        listOf(visit.folio, visit.officeNumber, visit.site, visit.room,
                            catalog.sections.first { it.id == question.section }.name, question.id,
                            question.title, status, value, if (active) question.severity else "",
                            if (active) question.recommendations[answer].orEmpty() else "")
                    }
                }),
            Sheet("Hallazgos", listOf("Folio", "Referencia EVA", "Unidad", "Cuarto", "Pregunta", "Respuesta",
                "Criticidad", "Recomendación"), visits.flatMap { visit ->
                catalog.findings(visit.answers).asSequence().map {
                    listOf(visit.folio, visit.officeNumber, visit.site, visit.room, it.question.title,
                        visit.answers[it.question.id].orEmpty(), it.question.severity, it.text)
                }
            }),
            Sheet("Evidencias", listOf("Folio", "Referencia EVA", "Unidad", "Cuarto", "Núm. de foto",
                "Archivo", "Tipo", "Ruta relativa"), visits.flatMap { visit ->
                visit.photos.asSequence().mapIndexed { index, photo ->
                    listOf(visit.folio, visit.officeNumber, visit.site, visit.room, index + 1,
                        photo.name, photo.mime, "Evidencias/${visit.id}/${photo.name}")
                }
            })
        ).let { sheets ->
            register.visits.singleOrNull()?.let { listOf(ficha(it, catalog)) + sheets } ?: sheets
        }
        ZipOutputStream(output).use { zip ->
            zip.xml("[Content_Types].xml", contentTypes(sheets.size))
            zip.xml("_rels/.rels", relationships(listOf("officeDocument" to "xl/workbook.xml")))
            zip.xml("xl/workbook.xml", """
                <workbook xmlns="$SHEET_NS" xmlns:r="$DOC_REL"><sheets>
                ${sheets.mapIndexed { i, sheet ->
                    """<sheet name="${sheet.name}" sheetId="${i + 1}" r:id="rId${i + 1}"/>"""
                }.joinToString("")}
                </sheets></workbook>
            """.trimIndent())
            zip.xml("xl/_rels/workbook.xml.rels", relationships(
                List(sheets.size) { "worksheet" to "worksheets/sheet${it + 1}.xml" } +
                    listOf("styles" to "styles.xml", "customXml" to "../$STATE_PART")
            ))
            zip.xml("xl/styles.xml", """
                <styleSheet xmlns="$SHEET_NS">
                 <numFmts count="1"><numFmt numFmtId="164" formatCode="dd/mm/yyyy hh:mm"/></numFmts>
                 <fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font></fonts>
                 <fills count="4"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill>
                  <fill><patternFill patternType="solid"><fgColor rgb="FF145737"/><bgColor indexed="64"/></patternFill></fill>
                  <fill><patternFill patternType="solid"><fgColor rgb="FFEAF3EE"/><bgColor indexed="64"/></patternFill></fill></fills>
                 <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
                 <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                 <cellXfs count="5">
                  <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
                  <xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
                  <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>
                  <xf numFmtId="0" fontId="0" fillId="3" borderId="0" xfId="0" applyFill="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
                  <xf numFmtId="164" fontId="0" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFill="1"/>
                 </cellXfs>
                 <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
                </styleSheet>
            """.trimIndent())
            sheets.forEachIndexed { index, sheet -> zip.sheet(index + 1, sheet) }
            val data = Base64.encodeToString(register.json().toString().toByteArray(), Base64.NO_WRAP)
            zip.xml(STATE_PART, """<telecom xmlns="urn:telecom:registro:1">$data</telecom>""")
        }
    }

    private fun notes(visit: Visit, visible: List<Question>): String =
        visible.firstOrNull { it.field == "observacionesTexto" }?.let { visit.answers[it.id] }.orEmpty()

    private fun ficha(visit: Visit, catalog: Catalog): Sheet {
        val visible = catalog.visible(visit.answers)
        return Sheet("Ficha", listOf("Campo", "Información"), sequenceOf(
            listOf("Folio", visit.folio),
            listOf("Referencia de documentos", visit.officeNumber),
            listOf("ID de unidad", visit.siteId),
            listOf("Unidad", visit.site),
            listOf("Cuarto", visit.room),
            listOf("Ciudad", visit.city),
            listOf("Evaluador", visit.evaluator),
            listOf("Matrícula", visit.number),
            listOf("Estado", visit.status),
            listOf("Fecha de evaluación", Time(visit.created, visit.zoneId)),
            listOf("Última modificación", Time(visit.modified, visit.zoneId)),
            listOf("Respuestas capturadas", visible.count { !visit.answers[it.id].isNullOrBlank() }),
            listOf("Preguntas aplicables", visible.size),
            listOf("Hallazgos", catalog.findings(visit.answers).size),
            listOf("Fotografías", visit.photos.size),
            listOf("Observaciones", notes(visit, visible))
        ))
    }

    fun read(input: InputStream): Register {
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.name == STATE_PART) {
                    val xml = zip.readBytes().toString(Charsets.UTF_8)
                    val encoded = xml.substringAfter("<telecom").substringAfter('>').substringBeforeLast("</telecom>")
                    return Register.read(JSONObject(Base64.decode(encoded, Base64.DEFAULT).toString(Charsets.UTF_8)))
                }
            }
        }
        error("Este archivo no contiene el registro de Telecom.")
    }

    private fun ZipOutputStream.xml(name: String, body: String) {
        putNextEntry(ZipEntry(name))
        write(xmlHeader.toByteArray())
        write(body.toByteArray())
        closeEntry()
    }

    private fun ZipOutputStream.sheet(index: Int, sheet: Sheet) {
        putNextEntry(ZipEntry("xl/worksheets/sheet$index.xml"))
        val last = ('A' + sheet.headers.lastIndex).toString()
        val columns = sheet.headers.mapIndexed { i, header ->
            val width = when (header) {
                "Información", "Observaciones", "Recomendación", "Hallazgo", "Ruta relativa" -> 65
                "Unidad", "Pregunta", "Archivo" -> 40
                "Folio", "Identificador interno" -> 34
                "Cuarto", "Evaluador", "Campo", "Respuesta" -> 30
                else -> maxOf(14, header.length + 2)
            }
            """<col min="${i + 1}" max="${i + 1}" width="$width" customWidth="1"/>"""
        }.joinToString("")
        write(("""
            $xmlHeader<worksheet xmlns="$SHEET_NS">
            <sheetViews><sheetView workbookViewId="0">
            <pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>
            </sheetView></sheetViews><cols>$columns</cols>
            <sheetData>
        """.trimIndent()).toByteArray())
        var rowNumber = 0
        (sequenceOf(sheet.headers) + sheet.rows).forEach { row ->
            rowNumber++
            val cells = row.mapIndexed { i, value ->
                val address = "${'A' + i}$rowNumber"
                when (value) {
                    is Time -> """<c r="$address" s="${if (rowNumber % 2 == 0) 4 else 1}"><v>${excelDate(value)}</v></c>"""
                    is Number -> """<c r="$address" s="${if (rowNumber % 2 == 0) 3 else 0}"><v>$value</v></c>"""
                    else -> {
                        val style = when {
                            rowNumber == 1 -> 2
                            rowNumber % 2 == 0 -> 3
                            else -> 0
                        }
                        """<c r="$address" t="inlineStr" s="$style"><is><t xml:space="preserve">${escape(value.toString())}</t></is></c>"""
                    }
                }
            }.joinToString("")
            write("""<row r="$rowNumber">$cells</row>""".toByteArray())
        }
        write("""</sheetData><autoFilter ref="A1:$last$rowNumber"/></worksheet>""".toByteArray())
        closeEntry()
    }

    private fun excelDate(value: Time): Double {
        val time = Instant.ofEpochMilli(value.value).atZone(ZoneId.of(value.zone))
        return ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), time.toLocalDate()) +
            time.toLocalTime().toSecondOfDay() / 86400.0
    }

    private fun escape(text: String): String = text.take(32767)
        .filter { it >= ' ' || it == '\t' || it == '\n' || it == '\r' }
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun relationships(items: List<Pair<String, String>>) = """
        <Relationships xmlns="$PACKAGE_REL">
        ${items.mapIndexed { i, (type, target) ->
            """<Relationship Id="rId${i + 1}" Type="$DOC_REL/$type" Target="$target"/>"""
        }.joinToString("")}
        </Relationships>
    """.trimIndent()

    private fun contentTypes(count: Int) = """
        <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
        <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
        <Default Extension="xml" ContentType="application/xml"/>
        <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
        <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
        ${(1..count).joinToString("") {
            """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
        }}
        </Types>
    """.trimIndent()

    private const val xmlHeader = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
}
