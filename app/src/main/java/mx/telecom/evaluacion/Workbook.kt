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
    private data class Time(val value: Long)

    fun write(output: OutputStream, register: Register, catalog: Catalog) {
        val visits = register.visits.asSequence()
        val sheets = listOf(
            Sheet("Perfil", listOf("Matrícula", "Evaluador", "Ciudad ID", "Ciudad"),
                register.profile?.let { profile -> profile.cities.asSequence().map { id ->
                    listOf(profile.number, profile.name, id, catalog.cities.find { it.id == id }?.name.orEmpty())
                } } ?: emptySequence()),
            Sheet("Evaluaciones", listOf("Folio", "Ciudad ID", "Ciudad", "Unidad ID", "Unidad", "Cuarto ID",
                "Cuarto", "Matrícula", "Evaluador", "Estado", "Creación", "Modificación"), visits.map {
                listOf(it.id, it.cityId, it.city, it.siteId, it.site, it.roomId, it.room, it.number, it.evaluator,
                    it.status, Time(it.created), Time(it.modified))
            }),
            Sheet("Respuestas", listOf("Folio", "Pregunta ID", "Sección", "Pregunta", "Estado", "Respuesta"),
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
                        listOf(visit.id, question.id, catalog.sections.first { it.id == question.section }.name,
                            question.title, status, value)
                    }
                }),
            Sheet("Evidencias", listOf("Folio", "Archivo", "Tipo", "Ruta relativa"), visits.flatMap { visit ->
                visit.photos.asSequence().map { listOf(visit.id, it.name, it.mime, "Evidencias/${visit.id}/${it.name}") }
            }),
            Sheet("Hallazgos", listOf("Folio", "Pregunta", "Criticidad", "Recomendación"), visits.flatMap { visit ->
                catalog.findings(visit.answers).asSequence().map {
                    listOf(visit.id, it.question.title, it.question.severity, it.text)
                }
            })
        )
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
                 <fonts count="2"><font><sz val="11"/><name val="Calibri"/></font><font><b/><sz val="11"/><name val="Calibri"/></font></fonts>
                 <fills count="2"><fill><patternFill patternType="none"/></fill><fill><patternFill patternType="gray125"/></fill></fills>
                 <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
                 <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                 <cellXfs count="3"><xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                  <xf numFmtId="164" fontId="0" fillId="0" borderId="0" xfId="0" applyNumberFormat="1"/>
                  <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/></cellXfs>
                 <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
                </styleSheet>
            """.trimIndent())
            sheets.forEachIndexed { index, sheet -> zip.sheet(index + 1, sheet) }
            val data = Base64.encodeToString(register.json().toString().toByteArray(), Base64.NO_WRAP)
            zip.xml(STATE_PART, """<telecom xmlns="urn:telecom:registro:1">$data</telecom>""")
        }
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
        write(("""
            $xmlHeader<worksheet xmlns="$SHEET_NS">
            <sheetViews><sheetView workbookViewId="0">
            <pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>
            </sheetView></sheetViews><cols><col min="1" max="${sheet.headers.size}" width="24" customWidth="1"/></cols>
            <sheetData>
        """.trimIndent()).toByteArray())
        var rowNumber = 0
        (sequenceOf(sheet.headers) + sheet.rows).forEach { row ->
            rowNumber++
            val cells = row.mapIndexed { i, value ->
                val address = "${'A' + i}$rowNumber"
                when (value) {
                    is Time -> """<c r="$address" s="1"><v>${excelDate(value.value)}</v></c>"""
                    is Number -> """<c r="$address"><v>$value</v></c>"""
                    else -> {
                        val style = if (rowNumber == 1) """ s="2"""" else ""
                        """<c r="$address" t="inlineStr"$style><is><t xml:space="preserve">${escape(value.toString())}</t></is></c>"""
                    }
                }
            }.joinToString("")
            write("""<row r="$rowNumber">$cells</row>""".toByteArray())
        }
        write("""</sheetData><autoFilter ref="A1:$last$rowNumber"/></worksheet>""".toByteArray())
        closeEntry()
    }

    private fun excelDate(epoch: Long): Double {
        val time = Instant.ofEpochMilli(epoch).atZone(ZoneId.systemDefault())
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
