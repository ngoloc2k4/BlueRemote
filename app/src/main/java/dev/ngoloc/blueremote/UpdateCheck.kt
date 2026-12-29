package dev.ngoloc.blueremote

import org.json.JSONObject

/** One published GitHub release, reduced to what the updater needs. */
data class ReleaseInfo(
    val build: Int,
    val versionName: String?,
    val notes: String,
    val apkUrl: String,
    val apkSize: Long,
    val sha256: String?
)

enum class UpdateDecision { UP_TO_DATE, AVAILABLE, SKIPPED }

/**
 * Pure update logic: release parsing, newer-build comparison, skip and
 * auto-check throttling. Network and install live in [Updater].
 *
 * Build numbers are the CI run number: versionCode = GITHUB_RUN_NUMBER and
 * releases are tagged build-N, so the two compare directly.
 */
object UpdateCheck {
    const val AUTO_CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000

    private val tagPattern = Regex("""^build-(\d+)$""")
    private val versionPattern = Regex("""BlueRemote (\d+\.\d+(?:\.\d+)?)""")
    private val sha256Pattern = Regex("""^[0-9a-fA-F]{64}$""")

    /** Parses the GitHub "latest release" JSON. Throws with a Vietnamese reason. */
    fun parseRelease(json: String): ReleaseInfo {
        val root = try {
            JSONObject(json)
        } catch (error: Exception) {
            throw IllegalArgumentException("Dữ liệu bản phát hành không đọc được")
        }
        val tag = root.optString("tag_name")
        val build = tagPattern.matchEntire(tag)?.groupValues?.get(1)?.toIntOrNull()
            ?: throw IllegalArgumentException("Bản phát hành mới nhất không có số build hợp lệ ($tag)")
        val notes = root.optString("body").trim()
        val versionName = versionPattern.find(notes)?.groupValues?.get(1)
            ?: versionPattern.find(root.optString("name"))?.groupValues?.get(1)
        val assets = root.optJSONArray("assets")
            ?: throw IllegalArgumentException("Bản phát hành không có file đính kèm")
        for (index in 0 until assets.length()) {
            val asset = assets.optJSONObject(index) ?: continue
            if (asset.optString("name") != "BlueRemote.apk") continue
            val url = asset.optString("browser_download_url")
            if (!url.startsWith("https://")) {
                throw IllegalArgumentException("Đường dẫn tải APK không hợp lệ")
            }
            val digest = asset.optString("digest").removePrefix("sha256:")
            return ReleaseInfo(
                build = build,
                versionName = versionName,
                notes = notes,
                apkUrl = url,
                apkSize = asset.optLong("size", -1),
                sha256 = digest.takeIf { sha256Pattern.matches(it) }?.lowercase()
            )
        }
        throw IllegalArgumentException("Bản phát hành không có file BlueRemote.apk")
    }

    /**
     * A skipped build stays quiet on auto-check but a manual check still
     * offers it; any build newer than the skipped one prompts again.
     */
    fun decide(releaseBuild: Int, currentBuild: Int, skippedBuild: Int, manual: Boolean): UpdateDecision = when {
        releaseBuild <= currentBuild -> UpdateDecision.UP_TO_DATE
        !manual && releaseBuild <= skippedBuild -> UpdateDecision.SKIPPED
        else -> UpdateDecision.AVAILABLE
    }

    private val releaseUrlPattern = Regex("""/releases/tag/build-(\d+)(?:[/?#].*)?$""")

    /** Build number from a .../releases/tag/build-N URL, or null. */
    fun parseBuildFromReleaseUrl(url: String): Int? =
        releaseUrlPattern.find(url)?.groupValues?.get(1)?.toIntOrNull()

    fun shouldAutoCheck(nowMs: Long, lastCheckMs: Long): Boolean =
        lastCheckMs <= 0 || nowMs - lastCheckMs >= AUTO_CHECK_INTERVAL_MS
}
