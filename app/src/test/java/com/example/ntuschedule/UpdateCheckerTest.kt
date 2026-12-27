package com.example.ntuschedule

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class UpdateCheckerTest {
    private val release = """{
        "tag_name":"v2.0.10","draft":false,"prerelease":false,
        "html_url":"https://github.com/UWPBOOM/NtuSchedule/releases/tag/v2.0.10",
        "assets":[{"name":"SHA256SUMS.txt","state":"uploaded"},
                  {"name":"NTU-Schedule-2.0.10.apk","state":"uploaded",
                   "browser_download_url":"https://example.invalid/untrusted.apk"}]
    }"""

    @Test fun sourcePreferenceIsLocalAndDefaultsToTheFirstMirror() {
        val profiles = listOf(ScheduleProfile(name = "课表"))
        assertEquals(UpdateSource.GH_PROXY, ScheduleData(profiles, emptyList(), emptyPreferences()).updateSource)
        assertEquals(UpdateSource.GH_PROXY, UpdateSource.fromHost("unknown.invalid"))
        for (source in UpdateSource.entries) {
            val prefs = mutablePreferencesOf(Prefs.updateSource to source.host)
            assertEquals(source, ScheduleData(profiles, emptyList(), prefs).updateSource)
        }
    }

    @Test fun versionsCompareNumericallyAndRejectNonReleaseNames() {
        val current = ReleaseVersion.parse("2.0.9")
        assertTrue(ReleaseVersion.parse("2.0.10") > current)
        assertTrue(ReleaseVersion.parse("2.1.0") > current)
        assertTrue(ReleaseVersion.parse("3.0.0") > ReleaseVersion.parse("2.99.99"))
        assertEquals(current, ReleaseVersion(2, 0, 9))
        for (bad in listOf("2.0", "2.0.9-preview", "2.0.10-rc1", "2.0.09", "3.0.0/other", "9999999999.1.1")) {
            assertThrows(IllegalArgumentException::class.java) { ReleaseVersion.parse(bad) }
        }
    }

    @Test fun onlyTheSelectedHostAndFixedProjectCanBeUsedForUpdates() {
        for (source in UpdateSource.entries) {
            val prefix = if (source == UpdateSource.GITHUB) "" else "https://${source.host}/"
            val metadata = if (source == UpdateSource.GH_PROXY_NET)
                "https://github.com/UWPBOOM/NtuSchedule/releases/latest/download/SHA256SUMS.txt"
            else "https://api.github.com/repos/UWPBOOM/NtuSchedule/releases/latest"
            assertEquals(prefix + metadata, source.metadataUrl)
            val version = if (source == UpdateSource.GH_PROXY_NET) ReleaseVersion(2, 0, 10)
                else source.parseRelease(release).version
            assertEquals(prefix + "https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.0.10/NTU-Schedule-2.0.10.apk",
                source.apkUrl(version))
        }
    }

    @Test fun apiRejectsDraftsPreviewsMissingApksAndOtherRepositories() {
        for (bad in listOf(
            release.replace("\"draft\":false", "\"draft\":true"),
            release.replace("\"prerelease\":false", "\"prerelease\":true"),
            release.replace("2.0.10", "2.0.10-beta"),
            release.replace("2.0.10.apk", "2.0.10-unsigned.apk"),
            release.replace("uploaded", "open"),
            release.replace("UWPBOOM", "another-owner"),
            release.replace("v2.0.10", "v2.0.10?redirect=example.invalid")
        )) {
            assertThrows(IllegalArgumentException::class.java) { UpdateSource.GH_PROXY.parseRelease(bad) }
        }
    }

    @Test fun assetOnlyMirrorAcceptsThePublishedChecksumFormat() {
        val source = UpdateSource.GH_PROXY_NET
        val sum = "de69827888a43eb07fe0741d35b440ff13a3f6ae15361bcf16a831769adfb704  NTU-Schedule-2.0.5.apk"
        assertEquals(ReleaseVersion(2, 0, 5), source.parseRelease("$sum\r\n").version)
        val multiple = listOf(sum.replace(".apk", "-unsigned.apk"), sum.replace(".apk", "-source.zip"),
            sum.replace(".apk", "-preview.apk"), sum)
        assertEquals(ReleaseVersion(2, 0, 5), source.parseRelease(multiple.joinToString("\n")).version)
        for (bad in listOf("<html>Blocked</html>", sum.drop(1), sum.replace(".apk", "-preview.apk"),
            sum.replace("NTU-Schedule", "another-app"), "$sum\n$sum", "$sum?download=1")) {
            assertThrows(IllegalArgumentException::class.java) { source.parseRelease(bad) }
        }
    }

    @Test fun metadataRedirectCannotSilentlySwitchSitesOrProtocols() {
        val start = URL(UpdateSource.GH_PROXY_NET.metadataUrl)
        val path = "/https://github.com/UWPBOOM/NtuSchedule/releases/download/v2.0.5/SHA256SUMS.txt"
        assertEquals("https://ghproxy.net$path", UpdateChecker.redirect(start, path).toString())
        for (location in listOf("http://ghproxy.net/file", "https://another.invalid", "//another.invalid/file",
            "https://ghproxy.net@another.invalid/file", "https://user@ghproxy.net/file", "https://ghproxy.net:8443/file")) {
            assertThrows(IllegalArgumentException::class.java) { UpdateChecker.redirect(start, location) }
        }
    }
}
