package io.github.jadenyuki4.orbitmusic

import com.grack.nanojson.JsonParser
import com.grack.nanojson.JsonParserException
import com.grack.nanojson.JsonObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal actual suspend fun latestRelease(): Result<ShinkiRelease?> = withContext(Dispatchers.IO) {
    try {
        Result.success(fetchRelease())
    } catch (error: IOException) {
        Result.failure(error)
    } catch (error: JsonParserException) {
        Result.failure(error)
    } catch (error: IllegalArgumentException) {
        Result.failure(error)
    }
}

private fun fetchRelease(): ShinkiRelease? {
    val url = URI.create("https://api.github.com/repos/JadenYuki4/Shinki-music/releases/latest").toURL()
    val connection = url.openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 6000
        connection.readTimeout = 6000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "Shinki-music")
        val status = connection.responseCode
        if (status == 404) return null
        if (status != 200) throw IOException("GitHub respondió HTTP $status")
        return connection.inputStream.use { stream ->
            val release = JsonParser.`object`().from(stream)
            val tag = requireNotNull(release.getString("tag_name")) { "La publicación no tiene versión." }
            versionParts(tag)
            val platform = System.getProperty("os.name").orEmpty()
            val formats = when {
                isAndroid -> setOf("apk")
                platform.startsWith("Windows", ignoreCase = true) -> setOf("msi")
                platform.startsWith("Linux", ignoreCase = true) -> setOf("deb", "rpm")
                else -> emptySet()
            }
            val downloadPrefix = "$RELEASES/download/$tag/"
            val downloads = release.getArray("assets").orEmpty().filterIsInstance<JsonObject>()
                .mapNotNull { it.getString("browser_download_url") }
                .filter { download ->
                    download.startsWith(downloadPrefix) &&
                        download.removePrefix(downloadPrefix).matches(Regex("[A-Za-z0-9._%+-]+")) &&
                        download.substringAfterLast('.').lowercase() in formats
                }
                .distinctBy { it.substringAfterLast('.').lowercase() }
            ShinkiRelease(tag, release.getString("body").orEmpty().take(6_000), downloads)
        }
    } finally { connection.disconnect() }
}
