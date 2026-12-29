package dev.ngoloc.blueremote

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric supplies the real org.json implementation for parse tests.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class UpdateCheckTest {
    private fun releaseJson(
        tag: String = "build-31",
        body: String = "Build #31 · BlueRemote 0.12\\n\\nGhi chú phát hành",
        assets: String = """[{"name":"BlueRemote.apk","browser_download_url":"https://github.com/ngoloc2k4/BlueRemote/releases/download/build-31/BlueRemote.apk","size":4616818,"digest":"sha256:${"a".repeat(64)}"}]"""
    ) = """{"tag_name":"$tag","name":"BlueRemote · build 31","body":"$body","assets":$assets}"""

    @Test fun parsesLatestRelease() {
        val release = UpdateCheck.parseRelease(releaseJson())
        assertEquals(31, release.build)
        assertEquals("0.12", release.versionName)
        assertTrue(release.notes.contains("Ghi chú phát hành"))
        assertTrue(release.apkUrl.endsWith("/build-31/BlueRemote.apk"))
        assertEquals(4616818L, release.apkSize)
        assertEquals("a".repeat(64), release.sha256)
    }

    @Test fun missingDigestAndVersionAreOptional() {
        val release = UpdateCheck.parseRelease(releaseJson(
            body = "Không ghi version",
            assets = """[{"name":"BlueRemote.apk","browser_download_url":"https://example.com/BlueRemote.apk","size":10}]"""
        ))
        assertNull(release.versionName)
        assertNull(release.sha256)
    }

    @Test fun rejectsMalformedJsonAndBadTag() {
        assertThrows(IllegalArgumentException::class.java) { UpdateCheck.parseRelease("not json") }
        assertThrows(IllegalArgumentException::class.java) {
            UpdateCheck.parseRelease(releaseJson(tag = "v0.12"))
        }
    }

    @Test fun rejectsMissingApkAsset() {
        assertThrows(IllegalArgumentException::class.java) {
            UpdateCheck.parseRelease(releaseJson(
                assets = """[{"name":"notes.txt","browser_download_url":"https://example.com/notes.txt","size":1}]"""
            ))
        }
        assertThrows(IllegalArgumentException::class.java) {
            UpdateCheck.parseRelease("""{"tag_name":"build-31","body":""}""")
        }
    }

    @Test fun decideComparesBuildNumbers() {
        assertEquals(UpdateDecision.AVAILABLE, UpdateCheck.decide(31, 30, -1, manual = false))
        assertEquals(UpdateDecision.UP_TO_DATE, UpdateCheck.decide(30, 30, -1, manual = false))
        assertEquals(UpdateDecision.UP_TO_DATE, UpdateCheck.decide(29, 30, -1, manual = true))
    }

    @Test fun skippedBuildStaysQuietUntilNewerOrManual() {
        assertEquals(UpdateDecision.SKIPPED, UpdateCheck.decide(31, 30, 31, manual = false))
        assertEquals(UpdateDecision.AVAILABLE, UpdateCheck.decide(32, 30, 31, manual = false))
        assertEquals(UpdateDecision.AVAILABLE, UpdateCheck.decide(31, 30, 31, manual = true))
    }

    @Test fun parsesBuildFromRedirectUrl() {
        assertEquals(31, UpdateCheck.parseBuildFromReleaseUrl(
            "https://github.com/ngoloc2k4/BlueRemote/releases/tag/build-31"))
        assertEquals(7, UpdateCheck.parseBuildFromReleaseUrl(
            "https://github.com/ngoloc2k4/BlueRemote/releases/tag/build-7?foo=bar"))
        assertNull(UpdateCheck.parseBuildFromReleaseUrl(
            "https://github.com/ngoloc2k4/BlueRemote/releases/latest"))
        assertNull(UpdateCheck.parseBuildFromReleaseUrl(
            "https://github.com/ngoloc2k4/BlueRemote/releases/tag/v0.12"))
    }

    @Test fun autoCheckThrottledToSixHours() {
        val hour = 60L * 60 * 1000
        assertTrue(UpdateCheck.shouldAutoCheck(nowMs = 100 * hour, lastCheckMs = 0))
        assertFalse(UpdateCheck.shouldAutoCheck(nowMs = 100 * hour, lastCheckMs = 99 * hour))
        assertTrue(UpdateCheck.shouldAutoCheck(nowMs = 100 * hour, lastCheckMs = 94 * hour))
        assertTrue(UpdateCheck.shouldAutoCheck(nowMs = 100 * hour, lastCheckMs = 90 * hour))
    }
}
