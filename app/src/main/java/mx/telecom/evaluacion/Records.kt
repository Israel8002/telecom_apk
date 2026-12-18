package mx.telecom.evaluacion

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import java.text.Normalizer

private val dateTime = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US)
fun displayDate(time: Long): String = dateTime.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

private val folioDate = DateTimeFormatter.ofPattern("ddMMyyyy", Locale.US)
private val documentDate = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US)

private fun fileToken(value: String): String = Normalizer.normalize(value.uppercase(Locale.ROOT), Normalizer.Form.NFD)
    .replace(Regex("[^A-Z0-9]"), "").take(56).ifBlank { "SINNOMBRE" }

internal data class Official(val name: String, val role: String) {
    companion object {
        val roles = listOf("Director(a)", "Administrador(a)", "Jefe de Conservación")

        fun validate(officials: List<Official>) {
            require(officials.size in 2..roles.size &&
                officials.all { it.name.isNotBlank() && it.name.length <= 100 && it.role in roles } &&
                officials.map { it.role }.distinct().size == officials.size &&
                officials.map { it.name.trim().lowercase(Locale.ROOT) }.distinct().size == officials.size
            ) { "Captura por lo menos dos personas diferentes, con nombre y cargo distintos." }
        }
    }
}

internal data class Profile(val number: String, val name: String, val cities: Set<String>) {
    fun json() = JSONObject().put("number", number).put("name", name).put("cities", JSONArray(cities.toList()))
}

internal data class Photo(val name: String, val mime: String) {
    init {
        require(legacyName.matches(name) || numberedName.matches(name))
    }

    val sequence: Int? get() = numberedName.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()

    fun json() = JSONObject().put("name", name).put("mime", mime)

    companion object {
        private val legacyName = Regex("""Foto-[a-f0-9-]{36}\.[a-z]{3,4}""")
        private val numberedName = Regex("""F(\d{2,})_[A-Z0-9]+_\d{8}\.[a-z]{3,4}""")
    }
}

internal data class Visit(
    val id: String,
    val cityId: String,
    val city: String,
    val siteId: Int,
    val site: String,
    val roomId: String,
    val room: String,
    val evaluator: String,
    val number: String,
    val created: Long,
    val modified: Long,
    val complete: Boolean = false,
    val answers: Map<String, String> = emptyMap(),
    val photos: List<Photo> = emptyList(),
    val step: String = "",
    val zoneId: String = ZoneId.systemDefault().id
) {
    val status get() = if (complete) "Finalizada" else "Borrador"
    private val localCreated get() = Instant.ofEpochMilli(created).atZone(ZoneId.of(zoneId))
    val folio get() = "${siteId}_${fileToken(site)}_${localCreated.format(folioDate)}"
    val officeNumber get() = "EVA-${localCreated.format(documentDate)}"
    val documentSuffix get() = "${officeNumber}_${fileToken(site)}_${fileToken(room)}"
    val unitDirectory get() = "${siteId}_${fileToken(site)}"
    val createdDisplay get() = dateTime.format(localCreated)

    fun photoName(sequence: Int, time: Long, extension: String): String {
        val date = folioDate.format(Instant.ofEpochMilli(time).atZone(ZoneId.of(zoneId)))
        return "F${sequence.toString().padStart(2, '0')}_${fileToken(room)}_$date.$extension"
    }

    fun photoLabel(photo: Photo, position: Int): String =
        if (photo.sequence != null) photo.name
        else photoName(position + 1, created, photo.name.substringAfterLast('.'))

    fun json() = JSONObject()
        .put("id", id).put("cityId", cityId).put("city", city).put("siteId", siteId).put("site", site)
        .put("roomId", roomId).put("room", room).put("evaluator", evaluator).put("number", number)
        .put("created", created).put("modified", modified).put("complete", complete)
        .put("answers", JSONObject(answers)).put("photos", JSONArray(photos.map { it.json() })).put("step", step).put("zoneId", zoneId)

    companion object {
        fun start(profile: Profile, city: City, site: Site, room: Room): Visit {
            val now = System.currentTimeMillis()
            val date = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.US)
                .format(Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()))
            val suffix = UUID.randomUUID().toString().take(8).uppercase(Locale.ROOT)
            return Visit("TEL-$date-$suffix", city.id, city.name, site.id, site.name, room.id, room.name,
                profile.name, profile.number, now, now)
        }

        fun read(json: JSONObject): Visit {
            val id = json.getString("id")
            require(id.matches(Regex("TEL-[0-9]{8}-[A-F0-9]{8}")))
            val answers = json.getJSONObject("answers")
            return Visit(
                id, json.getString("cityId"), json.getString("city"),
                json.getInt("siteId"), json.getString("site"), json.getString("roomId"), json.getString("room"),
                json.getString("evaluator"), json.getString("number"), json.getLong("created"),
                json.getLong("modified"), json.getBoolean("complete"),
                answers.keys().asSequence().associateWith { answers.getString(it) },
                json.getJSONArray("photos").objects().map { Photo(it.getString("name"), it.getString("mime")) },
                json.optString("step"),
                json.optString("zoneId").takeIf { runCatching { ZoneId.of(it) }.isSuccess } ?: ZoneId.systemDefault().id
            )
        }
    }
}

internal data class Register(val profile: Profile? = null, val visits: List<Visit> = emptyList()) {
    fun json() = JSONObject().put("schema", 1)
        .put("profile", profile?.json() ?: JSONObject.NULL)
        .put("visits", JSONArray(visits.map { it.json() }))

    companion object {
        fun read(json: JSONObject): Register {
            require(json.getInt("schema") == 1) { "La versión del libro de Telecom no es compatible." }
            val profile = json.optJSONObject("profile")?.let {
                Profile(it.getString("number"), it.getString("name"), it.getJSONArray("cities").strings().toSet())
            }
            return Register(profile, json.getJSONArray("visits").objects().map(Visit::read))
        }
    }
}
