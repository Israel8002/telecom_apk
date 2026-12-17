package mx.telecom.evaluacion

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private val dateTime = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm", Locale.US)
fun displayDate(time: Long): String = dateTime.format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))

internal data class Profile(val number: String, val name: String, val cities: Set<String>) {
    fun json() = JSONObject().put("number", number).put("name", name).put("cities", JSONArray(cities.toList()))
}

internal data class Photo(val name: String, val mime: String) {
    init {
        require(name.matches(Regex("Foto-[a-f0-9-]{36}\\.[a-z]{3,4}")))
    }

    fun json() = JSONObject().put("name", name).put("mime", mime)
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
    val step: String = ""
) {
    val status get() = if (complete) "Finalizada" else "Borrador"

    fun json() = JSONObject()
        .put("id", id).put("cityId", cityId).put("city", city).put("siteId", siteId).put("site", site)
        .put("roomId", roomId).put("room", room).put("evaluator", evaluator).put("number", number)
        .put("created", created).put("modified", modified).put("complete", complete)
        .put("answers", JSONObject(answers)).put("photos", JSONArray(photos.map { it.json() })).put("step", step)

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
                json.optString("step")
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
