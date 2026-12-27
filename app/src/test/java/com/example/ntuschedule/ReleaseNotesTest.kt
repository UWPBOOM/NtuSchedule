package com.example.ntuschedule

import java.net.URI
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ReleaseNotesTest {
    private val next = installedVersion.copy(patch = installedVersion.patch + 1)
    private val page = "$PROJECT_URL/releases/tag/v$next"
    private val apk = "NTU-Schedule-$next.apk"

    private fun payload(body: Any? = null): String = JSONObject()
        .put("tag_name", "v$next")
        .put("draft", false).put("prerelease", false)
        .put("html_url", page).put("body", body)
        .put("assets", JSONArray().put(JSONObject().put("name", apk).put("state", "uploaded")
            .put("browser_download_url", "https://example.invalid/other.apk")))
        .toString()

    @Test fun allApiSourcesUseValidatedProjectAndPlainTextNotes() {
        val raw = """
            **[下载 APK](https://example.invalid/other.apk)** · [对应源码](https://example.invalid)
            支持 Android 8.0 及以上版本。

            ### 课表更新
            - **自动备份**，支持[撤销](https://example.invalid/undo)
            + <b>优化</b>课表预览
            * 修复 `JSON` 导入
            ![截图](https://example.invalid/demo.png)
            [使用指南](https://example.invalid/docs)
        """.trimIndent().replace("\n", "\r\n")
        val expected = "课表更新\n• 自动备份，支持撤销\n• 优化课表预览\n• 修复 JSON 导入"
        for (source in UpdateSource.entries.filterNot { it == UpdateSource.GH_PROXY_NET }) {
            val info = source.parseRelease(payload(raw))
            assertEquals(ReleaseInfo(next, expected), info)
            assertEquals("https", URI(source.metadataUrl).scheme)
            val download = URI(source.apkUrl(info.version))
            assertEquals("https", download.scheme)
            assertEquals(source.host, download.host)
            assertTrue(download.path.endsWith("/UWPBOOM/NtuSchedule/releases/download/v$next/$apk"))
        }
    }

    @Test fun notesCannotMakeAnInsecureOrUnrelatedReleaseValid() {
        val json = JSONObject(payload("升级链接 https://example.invalid/fake.apk"))
        for (wrong in listOf(page.replace("https:", "http:"), page.replace("UWPBOOM", "SomeoneElse"))) {
            assertThrows(IllegalArgumentException::class.java) {
                UpdateSource.GITHUB.parseRelease(json.put("html_url", wrong).toString())
            }
        }
    }

    @Test fun missingNotesAndAssetOnlySourceStillReturnTheValidatedVersion() {
        for (body in listOf(null, JSONObject.NULL, " ", 42, "[下载](https://example.invalid)")) {
            assertEquals(ReleaseInfo(next), UpdateSource.GITHUB.parseRelease(payload(body)))
        }
        val checksum = "a".repeat(64) + "  $apk\n"
        assertEquals(ReleaseInfo(next), UpdateSource.GH_PROXY_NET.parseRelease(checksum))
    }

    @Test fun limitsCachedNotesWithoutSplittingAnEmojiOrKeepingHiddenDirections() {
        val clean = releaseNotes("修复\u202e导入\u0000\u2066\nhttps://example.invalid/file")
        assertEquals("修复导入", clean)
        val long = releaseNotes("中".repeat(2998) + "📆" + "后续".repeat(20000))
        assertTrue(long.length <= 3000)
        assertTrue(long.endsWith("…"))
        assertFalse(long.dropLast(1).last().isHighSurrogate())
    }
}
