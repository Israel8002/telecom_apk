package mx.telecom.evaluacion

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal fun JSONArray.objects() = List(length()) { getJSONObject(it) }
internal fun JSONArray.strings() = List(length()) { getString(it) }

internal data class City(val id: String, val name: String)
internal data class Site(val id: Int, val cityId: String, val name: String, val type: String)
internal data class Room(val id: String, val siteId: Int, val name: String)
internal data class Section(val id: String, val name: String)
internal data class Condition(val questionId: String, val operator: String, val value: String)
internal data class Finding(val question: Question, val text: String)

internal data class Question(
    val id: String,
    val section: String,
    val title: String,
    val description: String,
    val type: String,
    val required: Boolean,
    val enabled: Boolean,
    val condition: Condition?,
    val options: List<String>,
    val limits: IntRange?,
    val severity: String,
    val recommendations: Map<String, String>,
    val field: String
) {
    fun error(value: String): String? {
        if (value.isBlank()) return if (required) "Completa esta respuesta." else null
        if (type == "radio" && value !in options) return "Selecciona una de las opciones."
        if (type == "number" && (value.toIntOrNull()?.let { limits == null || it in limits } != true)) {
            return limits?.let { "Ingresa un número entero entre ${it.first} y ${it.last}." }
                ?: "Ingresa un número entero."
        }
        return null
    }
}

internal class Catalog(context: Context) {
    private val data = context.assets.open("catalog.json").bufferedReader().use { JSONObject(it.readText()) }
    val cities = data.getJSONArray("cities").objects().map { City(it.getString("id"), it.getString("nombre")) }
    val sites = data.getJSONArray("units").objects().filter { it.getBoolean("activo") }.map {
        Site(it.getInt("id"), it.getString("cityId"), it.getString("nombre"), it.getString("tipo"))
    }
    val rooms = data.getJSONArray("rooms").objects().map {
        Room(it.getString("id"), it.getInt("unitId"), it.getString("nombre"))
    }
    val sections = data.getJSONArray("sections").objects().map { Section(it.getString("id"), it.getString("nombre")) }
    val questions = data.getJSONArray("questions").objects().sortedBy { it.getInt("orden") }.map {
        Question(
            it.getString("id"), it.getString("seccion"), it.getString("titulo"),
            it.getString("descripcion"), it.getString("tipo"), it.getBoolean("required"),
            it.optBoolean("visible", true),
            it.optJSONObject("visibleIf")?.let { rule ->
                Condition(rule.getString("question"), rule.getString("operator"), rule.getString("value"))
            },
            it.optJSONArray("opciones")?.strings().orEmpty(),
            it.optJSONObject("validation")?.let { rule -> rule.getInt("min")..rule.getInt("max") },
            it.getString("criticidad"),
            it.optJSONArray("recommendations")?.objects()?.associate { item ->
                item.getString("when") to item.getString("text")
            }.orEmpty(),
            it.getString("jsonField")
        )
    }
    val pdfLayout: JSONObject = data.getJSONObject("pdfLayout")
    private val byId = questions.associateBy { it.id }

    init {
        require(byId.size == questions.size)
        questions.forEach { question ->
            question.condition?.let {
                require(it.operator == "equals" && it.questionId in byId)
                require(questions.indexOf(byId.getValue(it.questionId)) < questions.indexOf(question))
            }
        }
    }

    fun visible(answers: Map<String, String>): List<Question> {
        val included = mutableSetOf<String>()
        return questions.filter { question ->
            val rule = question.condition
            val show = question.enabled && (rule == null ||
                (rule.questionId in included && answers[rule.questionId] == rule.value))
            if (show) included += question.id
            show
        }
    }

    fun findings(answers: Map<String, String>): List<Finding> = visible(answers).mapNotNull { question ->
        question.recommendations[answers[question.id]]?.let { Finding(question, it) }
    }
}
