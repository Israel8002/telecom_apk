package mx.telecom.evaluacion

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HttpsURLConnection

internal data class AvailableRelease(val version: String, val assetId: Long, val size: Long, val digest: String)
internal data class ReleaseResult(val available: AvailableRelease?, val accessRequired: Boolean = false)

internal class ReleaseCheck(private val context: Context) {
    private val prefs = context.getSharedPreferences("telecom_updates", Context.MODE_PRIVATE)
    val configured get() = prefs.contains("token")

    fun configure(token: String?) {
        if (token.isNullOrBlank()) {
            check(prefs.edit().remove("token").remove("iv").commit())
            return
        }
        require(token.length <= 300 && token.matches(Regex("[A-Za-z0-9_]+"))) { "Revisa el formato del token." }
        check(latest(token, requireAccess = true).let { !it.accessRequired }) { "GitHub no concedió acceso al repositorio." }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.doFinal(token.toByteArray())
        check(prefs.edit().putString("token", Base64.encodeToString(bytes, Base64.NO_WRAP))
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP)).commit())
    }

    fun latest(): ReleaseResult = latest(credential(), false)

    private fun latest(token: String?, requireAccess: Boolean): ReleaseResult {
        val connection = request(URL("$api/releases/latest"), "application/vnd.github+json", token)
        try {
            if (connection.responseCode == 404 && requireAccess) {
                val repo = request(URL(api), "application/vnd.github+json", token)
                try {
                    return ReleaseResult(null, repo.responseCode != 200)
                } finally {
                    repo.disconnect()
                }
            }
            if (connection.responseCode in setOf(401, 403, 404)) return ReleaseResult(null, true)
            check(connection.responseCode == 200) { "GitHub no está disponible en este momento." }
            val release = connection.inputStream.bufferedReader().use { JSONObject(it.readText()) }
            val tag = release.optString("tag_name")
            val version = versionPattern.matchEntire(tag)?.groupValues?.drop(1)?.joinToString(".")
                ?: return ReleaseResult(null)
            if (!isNewer(version, installed().versionName.orEmpty())) return ReleaseResult(null)
            val asset = release.getJSONArray("assets").objects().firstOrNull {
                it.optString("name") == "Telecom-$version.apk" && it.optString("state") == "uploaded" &&
                    it.optString("browser_download_url") == "https://github.com/$repository/releases/download/$tag/Telecom-$version.apk"
            } ?: return ReleaseResult(null)
            val assetId = asset.getLong("id")
            val size = asset.getLong("size")
            check(assetId > 0 && size in 1..maxSize) { "El instalador publicado tiene un tamaño inválido." }
            return ReleaseResult(AvailableRelease(version, assetId, size, asset.optString("digest")))
        } finally {
            connection.disconnect()
        }
    }

    fun download(release: AvailableRelease): File {
        val directory = File(context.cacheDir, "actualizaciones").apply { mkdirs() }
        val file = File(directory, "Telecom-${release.version}.apk")
        val source = URL("$api/releases/assets/${release.assetId}")
        var connection = request(source, "application/octet-stream", credential())
        try {
            repeat(4) {
                if (connection.responseCode in setOf(301, 302, 303, 307, 308)) {
                    val target = URL(connection.url, connection.getHeaderField("Location")
                        ?: error("GitHub no devolvió una URL de descarga."))
                    check(target.protocol == "https" && target.port in setOf(-1, 443) &&
                        target.userInfo == null && target.host in downloadHosts)
                    connection.disconnect()
                    // Credentials only go to the fixed GitHub API endpoint.
                    connection = request(target, "application/octet-stream", null)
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

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        return store.getKey(keyAlias, null) as? SecretKey ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        ).apply {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    private fun credential(): String? {
        val data = prefs.getString("token", null) ?: return null
        val iv = prefs.getString("iv", null) ?: error("Vuelve a configurar el acceso a GitHub.")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
        return cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }

    private fun request(url: URL, accept: String, token: String?): HttpsURLConnection =
        (url.openConnection() as HttpsURLConnection).apply {
            connectTimeout = 5000
            readTimeout = 15000
            instanceFollowRedirects = false
            setRequestProperty("Accept", accept)
            setRequestProperty("User-Agent", "Telecom-Android")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }

    companion object {
        private const val repository = "Israel8002/telecom_apk"
        private const val api = "https://api.github.com/repos/$repository"
        private const val keyAlias = "telecom_github_updates"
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
