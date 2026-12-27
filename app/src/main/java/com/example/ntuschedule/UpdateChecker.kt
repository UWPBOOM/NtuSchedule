package com.example.ntuschedule

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.SocketTimeoutException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

internal const val PROJECT_URL = "https://github.com/UWPBOOM/NtuSchedule"
internal const val LATEST_RELEASE_URL = "$PROJECT_URL/releases/latest"
private const val RELEASE_API = "https://api.github.com/repos/UWPBOOM/NtuSchedule/releases/latest"

internal data class ReleaseVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<ReleaseVersion> {
    override fun compareTo(other: ReleaseVersion) =
        compareValuesBy(this, other, ReleaseVersion::major, ReleaseVersion::minor, ReleaseVersion::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val pattern = Regex("""(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})\.(0|[1-9]\d{0,8})""")

        fun parse(text: String): ReleaseVersion {
            val (major, minor, patch) = requireNotNull(pattern.matchEntire(text)).destructured
            return ReleaseVersion(major.toInt(), minor.toInt(), patch.toInt())
        }
    }
}

internal data class ReleaseInfo(val version: ReleaseVersion, val notes: String = "")

internal enum class UpdateSource(val host: String) {
    GH_PROXY("gh-proxy.com"),
    GH_PROXY_NET("ghproxy.net"),
    GH_PROXY_ORG("gh-proxy.org"),
    GITHUB("github.com");

    val label get() = if (this == GITHUB) "GitHub 官网" else "镜像 · $host"
    private fun route(url: String) = if (this == GITHUB) url else "https://$host/$url"

    // ghproxy.net supports release assets but does not proxy api.github.com.
    val metadataUrl get() = route(if (this == GH_PROXY_NET) "$LATEST_RELEASE_URL/download/SHA256SUMS.txt" else RELEASE_API)

    // Build the URL locally. Never launch a URL supplied by a mirror.
    fun apkUrl(version: ReleaseVersion) =
        route("$PROJECT_URL/releases/download/v$version/NTU-Schedule-$version.apk")

    fun parseRelease(body: String): ReleaseInfo {
        if (this == GH_PROXY_NET) {
            // Some releases also list source archives, preview and unsigned builds.
            val version = body.removePrefix("\uFEFF").lineSequence().filter { it.isNotBlank() }
                .map { requireNotNull(checksum.matchEntire(it.trim())).groupValues[1] }
                .mapNotNull { apkName.matchEntire(it)?.groupValues?.get(1) }
                .singleOrNull()
            return ReleaseInfo(ReleaseVersion.parse(requireNotNull(version)))
        }
        val release = JSONObject(body)
        require(!release.getBoolean("draft") && !release.getBoolean("prerelease"))
        val tag = release.getString("tag_name")
        require(tag.startsWith('v') && release.getString("html_url") == "$PROJECT_URL/releases/tag/$tag")
        val version = ReleaseVersion.parse(tag.drop(1))
        val assets = release.getJSONArray("assets")
        require((0 until assets.length()).any { index ->
            val asset = assets.getJSONObject(index)
            asset.optString("name") == "NTU-Schedule-$version.apk" && asset.optString("state") == "uploaded"
        })
        return ReleaseInfo(version, releaseNotes(release.opt("body") as? String))
    }

    companion object {
        private val checksum = Regex("""[0-9a-fA-F]{64} [ *](\S+)""")
        private val apkName = Regex("""NTU-Schedule-([0-9.]+)\.apk""")
        fun fromHost(value: String?) = entries.find { it.host == value } ?: GH_PROXY
    }
}

internal object UpdateChecker {
    private const val MAX_BYTES = 256 * 1024

    suspend fun latest(source: UpdateSource): ReleaseInfo = withContext(Dispatchers.IO) {
        withTimeoutOrNull(12_000) {
            var url = URL(source.metadataUrl)
            repeat(4) {
                ensureActive()
                val connection = url.openConnection() as HttpsURLConnection
                try {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = 5_000
                    connection.readTimeout = 5_000
                    connection.useCaches = false
                    connection.setRequestProperty("User-Agent", "NtuSchedule-Update")
                    connection.setRequestProperty("Cache-Control", "no-cache")
                    when (connection.responseCode) {
                        301, 302, 303, 307, 308 -> {
                            val location = connection.getHeaderField("Location") ?: throw IOException()
                            url = redirect(url, location)
                        }
                        200 -> {
                            require(connection.contentLengthLong <= MAX_BYTES)
                            val body = connection.inputStream.use { readMetadata(it) }
                            return@withTimeoutOrNull source.parseRelease(body)
                        }
                        else -> throw IOException()
                    }
                } finally {
                    connection.disconnect()
                }
            }
            throw IOException()
        } ?: throw SocketTimeoutException()
    }

    private suspend fun readMetadata(input: InputStream): String {
        val bytes = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            coroutineContext.ensureActive()
            val count = input.read(buffer)
            if (count < 0) return bytes.toString("UTF-8")
            require(bytes.size() + count <= MAX_BYTES)
            bytes.write(buffer, 0, count)
        }
    }

    internal fun redirect(current: URL, location: String): URL {
        val next = URL(current, location)
        require(next.protocol == "https" && next.host == current.host && next.port == -1 && next.userInfo == null)
        return next
    }
}
