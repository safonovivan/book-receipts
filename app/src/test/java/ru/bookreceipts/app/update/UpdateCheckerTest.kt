package ru.bookreceipts.app.update

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    private val sha = "a".repeat(64)

    private fun releaseJson(
        tag: String,
        apkName: String? = "book-receipts-${tag.removePrefix("v")}.apk",
        digest: String? = "sha256:$sha",
        draft: Boolean = false,
        prerelease: Boolean = false
    ): String {
        val assets = JSONArray()
        if (apkName != null) {
            val apk = JSONObject()
                .put("name", apkName)
                .put(
                    "browser_download_url",
                    "https://github.com/safonovivan/book-receipts/releases/download/$tag/$apkName"
                )
                .put("size", 1234L)
            if (digest != null) apk.put("digest", digest)
            assets.put(apk)
        }
        assets.put(
            JSONObject()
                .put("name", "README-book-receipts.txt")
                .put("browser_download_url", "https://example.com/readme")
                .put("size", 10L)
        )
        return JSONObject()
            .put("tag_name", tag)
            .put("name", "Release $tag")
            .put("html_url", "https://github.com/safonovivan/book-receipts/releases/tag/$tag")
            .put("draft", draft)
            .put("prerelease", prerelease)
            .put("assets", assets)
            .toString()
    }

    @Test
    fun newerReleaseIsAvailable() {
        val result = parseGitHubRelease(releaseJson("v1.2.1"), "1.2.0")
        assertTrue(result is UpdateCheck.Available)
        val release = (result as UpdateCheck.Available).release
        assertEquals("1.2.1", release.version)
        assertEquals("v1.2.1", release.tag)
        assertEquals("book-receipts-1.2.1.apk", release.apkName)
        assertEquals(sha, release.sha256)
        assertEquals(1234L, release.apkSize)
        assertEquals(
            "https://github.com/safonovivan/book-receipts/releases/download/v1.2.1/book-receipts-1.2.1.apk",
            release.apkUrl
        )
    }

    @Test
    fun sameVersionIsUpToDate() {
        assertEquals(UpdateCheck.UpToDate, parseGitHubRelease(releaseJson("v1.2.0"), "1.2.0"))
    }

    @Test
    fun olderVersionIsUpToDate() {
        assertEquals(UpdateCheck.UpToDate, parseGitHubRelease(releaseJson("v1.1.9"), "1.2.0"))
    }

    @Test
    fun versionComparisonHandlesMultiDigitParts() {
        assertEquals(1, compareVersions("v1.10.0", "1.2.9"))
        assertEquals(0, compareVersions("1.2.0", "v1.2.0"))
        assertEquals(-1, compareVersions("1.2.0", "1.2.1"))
        assertNull(parseVersion("1.2"))
        assertNull(parseVersion("1.2.x"))
        assertNull(compareVersions("not-a-version", "1.2.0"))
    }

    @Test
    fun missingApkAssetFails() {
        val result = parseGitHubRelease(releaseJson("v1.2.1", apkName = null), "1.2.0")
        assertTrue(result is UpdateCheck.Failure)
        assertTrue((result as UpdateCheck.Failure).message.contains("APK"))
    }

    @Test
    fun missingDigestFails() {
        val result = parseGitHubRelease(releaseJson("v1.2.1", digest = null), "1.2.0")
        assertTrue(result is UpdateCheck.Failure)
        assertTrue((result as UpdateCheck.Failure).message.contains("контрольная сумма"))
    }

    @Test
    fun unpublishedReleaseFails() {
        val result = parseGitHubRelease(releaseJson("v1.2.1", draft = true), "1.2.0")
        assertTrue(result is UpdateCheck.Failure)
    }

    @Test
    fun sha256HexMatchesKnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            UpdateDownloader.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }
}
