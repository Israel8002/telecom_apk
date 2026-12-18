package mx.telecom.evaluacion

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

internal data class AvailableRelease(val version: String, val assetId: Long, val size: Long, val digest: String)

internal class ReleaseCheck(private val context: Context) {
    fun latest(): AvailableRelease? {
        val connection = request(URL("$api/releases/latest"), "application/vnd.github+json")
        try {
            check(connection.responseCode == 200) { "GitHub no está disponible en este momento." }
            val release = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val tag = release.optString("tag_name")
            val version = versionPattern.matchEntire(tag)?.groupValues?.drop(1)?.joinToString(".")
                ?: return null
            if (!isNewer(version, installed().versionName.orEmpty())) return null
            val asset = release.getJSONArray("assets").objects().firstOrNull {
                it.optString("name") == "Telecom-$version.apk" && it.optString("state") == "uploaded" &&
                    it.optString("browser_download_url") == "https://github.com/$repository/releases/download/$tag/Telecom-$version.apk"
            } ?: return null
            val assetId = asset.getLong("id")
            val size = asset.getLong("size")
            check(assetId > 0 && size in 1..maxSize) { "El instalador publicado tiene un tamaño inválido." }
            return AvailableRelease(version, assetId, size, asset.optString("digest"))
        } finally {
            connection.disconnect()
        }
    }

    fun download(release: AvailableRelease): File {
        val directory = File(context.cacheDir, "actualizaciones").apply { mkdirs() }
        val file = File(directory, "Telecom-${release.version}.apk")
        val source = URL("$api/releases/assets/${release.assetId}")
        var connection = request(source, "application/octet-stream")
        try {
            repeat(4) {
                if (connection.responseCode in setOf(301, 302, 303, 307, 308)) {
                    val target = URL(connection.url, connection.getHeaderField("Location")
                        ?: error("GitHub no devolvió una URL de descarga."))
                    check(target.protocol == "https" && target.port in setOf(-1, 443) &&
                        target.userInfo == null && target.host in downloadHosts)
                    connection.disconnect()
                    connection = request(target, "application/octet-stream")
                }
            }
            check(connection.responseCode == 200) { "No se pudo descargar el instalador de GitHub." }
            val hash = MessageDigest.getInstance("SHA-256")
            var length = 0L
            connection.inputStream.use { input ->
                file.outputStream().buffered().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        length += count
                        check(length <= release.size) { "El instalador supera el tamaño publicado." }
                        output.write(buffer, 0, count)
                        hash.update(buffer, 0, count)
                    }
                }
            }
            check(length == release.size) { "La descarga quedó incompleta." }
            if (release.digest.startsWith("sha256:")) {
                val actual = hash.digest().joinToString("") { "%02x".format(it) }
                check(actual.equals(release.digest.removePrefix("sha256:"), ignoreCase = true)) {
                    "La descarga no coincide con la huella publicada."
                }
            }
            verifyApk(file, release.version)
            return file
        } catch (failure: Exception) {
            file.delete()
            throw failure
        } finally {
            connection.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private fun signatureFlags() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun installed(): PackageInfo = context.packageManager.getPackageInfo(context.packageName, signatureFlags())

    @Suppress("DEPRECATION")
    private fun verifyApk(file: File, version: String) {
        val current = installed()
        val candidate = context.packageManager.getPackageArchiveInfo(file.absolutePath, signatureFlags())
            ?: error("El archivo no es una APK válida.")
        fun signatures(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28)
            info.signingInfo?.apkContentsSigners.orEmpty().toSet() else info.signatures.orEmpty().toSet()
        fun code(info: PackageInfo) = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
        val actualSigners = signatures(candidate)
        check(candidate.packageName == current.packageName && candidate.versionName == version &&
            code(candidate) > code(current) && actualSigners.isNotEmpty() && actualSigners == signatures(current)) {
            "La APK no coincide con la firma, paquete o versión esperados de Telecom."
        }
    }

    private fun request(url: URL, accept: String): HttpsURLConnection =
        (url.openConnection() as HttpsURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 15000
            instanceFollowRedirects = false
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "Telecom-Android")
        }

    companion object {
        private const val repository = "Israel8002/telecom_apk"
        private const val api = "https://api.github.com/repos/$repository"
        private const val maxSize = 200L * 1024 * 1024
        private val versionPattern = Regex("""v?(\d+)\.(\d+)\.(\d+)""")
        private val downloadHosts = setOf("github.com", "objects.githubusercontent.com",
            "release-assets.githubusercontent.com", "github-releases.githubusercontent.com")

        internal fun isNewer(candidate: String, installed: String): Boolean {
            fun parts(version: String): List<Int>? {
                val matches = versionPattern.matchEntire(version) ?: return null
                return matches.groupValues.drop(1).map { it.toIntOrNull() ?: return null }
            }
            val remote = parts(candidate) ?: return false
            val local = parts(installed) ?: return false
            val difference = remote.zip(local).firstOrNull { (a, b) -> a != b } ?: return false
            return difference.first > difference.second
        }
    }
}
