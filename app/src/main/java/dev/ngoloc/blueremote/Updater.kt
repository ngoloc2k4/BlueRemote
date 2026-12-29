package dev.ngoloc.blueremote

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.security.MessageDigest
import java.util.concurrent.CancellationException

class UpdateException(message: String) : Exception(message)

/**
 * Finds the newest public GitHub release (repo must be public; no token),
 * downloads the APK and verifies it before the system installer ever sees it.
 * All functions block: call them off the main thread.
 *
 * The core check follows the /releases/latest redirect to .../tag/build-N,
 * which has no API rate limit. The REST API is only best-effort enrichment
 * for release notes, size and SHA-256 digest: unauthenticated API calls are
 * limited to 60/hour per IP, so a rate-limited API must never block updating
 * (size then comes from Content-Length; package, versionCode and signing
 * certificate verification stay mandatory either way).
 */
object Updater {
    private const val LATEST_PAGE_URL =
        "https://github.com/ngoloc2k4/BlueRemote/releases/latest"
    private const val LATEST_API_URL =
        "https://api.github.com/repos/ngoloc2k4/BlueRemote/releases/latest"
    private const val DOWNLOAD_BASE_URL =
        "https://github.com/ngoloc2k4/BlueRemote/releases/download"
    private const val USER_AGENT = "BlueRemote-Android-Updater"

    fun checkLatest(): ReleaseInfo {
        val build = latestBuildFromRedirect()
        // Enrichment only: notes/size/digest when the API answers and agrees
        // on the build; any API failure (incl. rate limit) falls back to the
        // plain download URL so the update flow still works.
        val enriched = runCatching { checkLatestViaApi() }.getOrNull()
        if (enriched != null && enriched.build == build) return enriched
        return ReleaseInfo(
            build = build,
            versionName = null,
            notes = "",
            apkUrl = "$DOWNLOAD_BASE_URL/build-$build/BlueRemote.apk",
            apkSize = -1,
            sha256 = null
        )
    }

    /** HEAD /releases/latest redirects to .../releases/tag/build-N. */
    private fun latestBuildFromRedirect(): Int {
        val connection = open(LATEST_PAGE_URL).apply {
            instanceFollowRedirects = false
            requestMethod = "HEAD"
        }
        try {
            val code = connection.responseCode
            if (code in 300..399) {
                val location = connection.getHeaderField("Location").orEmpty()
                return UpdateCheck.parseBuildFromReleaseUrl(location)
                    ?: throw UpdateException("Không đọc được số build của bản phát hành mới nhất")
            }
            throw httpError(connection, code)
        } catch (error: UpdateException) {
            throw error
        } catch (error: Exception) {
            throw networkError(error)
        } finally {
            connection.disconnect()
        }
    }

    private fun checkLatestViaApi(): ReleaseInfo {
        val connection = open(LATEST_API_URL)
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw httpError(connection, code)
            val body = connection.inputStream.bufferedReader().use { reader ->
                val text = reader.readText()
                if (text.length > 1_000_000) throw UpdateException("Dữ liệu bản phát hành quá lớn")
                text
            }
            return try {
                UpdateCheck.parseRelease(body)
            } catch (error: IllegalArgumentException) {
                throw UpdateException(error.message ?: "Dữ liệu bản phát hành không đọc được")
            }
        } catch (error: UpdateException) {
            throw error
        } catch (error: Exception) {
            throw networkError(error)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Downloads to [destination] (a .part file the caller renames on success),
     * reporting (downloaded, total) bytes. Throws CancellationException when
     * [isCancelled] turns true; the partial file is the caller's to delete.
     */
    fun download(
        release: ReleaseInfo,
        destination: File,
        isCancelled: () -> Boolean,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ) {
        val connection = open(release.apkUrl)
        try {
            val code = connection.responseCode // GitHub redirects to a signed CDN URL; HttpURLConnection follows GET redirects.
            if (code != HttpURLConnection.HTTP_OK) throw httpError(connection, code)
            val total = if (release.apkSize > 0) release.apkSize else connection.contentLengthLong
            destination.parentFile?.mkdirs()
            var downloaded = 0L
            connection.inputStream.use { input ->
                destination.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (isCancelled()) throw CancellationException()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }
            if (isCancelled()) throw CancellationException()
        } catch (error: CancellationException) {
            throw error
        } catch (error: UpdateException) {
            throw error
        } catch (error: Exception) {
            if (isCancelled()) throw CancellationException()
            throw networkError(error)
        } finally {
            connection.disconnect()
        }
    }

    /**
     * Returns null when [file] is safe to hand to the installer, otherwise a
     * Vietnamese reason. Checks size, SHA-256 (when GitHub provides one),
     * package name, a strictly newer versionCode, and that the signing
     * certificate matches the installed app, so a tampered or wrong APK is
     * rejected here instead of failing obscurely in the installer.
     */
    fun verify(context: Context, file: File, release: ReleaseInfo, currentBuild: Int): String? {
        if (!file.isFile || file.length() == 0L) return "File cập nhật không tồn tại hoặc rỗng"
        if (release.apkSize > 0 && file.length() != release.apkSize) {
            return "Kích thước file tải về không khớp (${file.length()} / ${release.apkSize} byte)"
        }
        if (release.sha256 != null && sha256(file) != release.sha256) {
            return "Mã kiểm tra SHA-256 không khớp, file có thể đã hỏng khi tải"
        }
        val archive = archiveInfo(context, file)
            ?: return "File tải về không phải APK hợp lệ"
        if (archive.packageName != context.packageName) {
            return "APK tải về thuộc ứng dụng khác (${archive.packageName})"
        }
        val archiveBuild = versionCode(archive)
        if (archiveBuild <= currentBuild) {
            return "APK tải về không mới hơn bản đang dùng (build $archiveBuild)"
        }
        val installed = installedInfo(context) ?: return "Không đọc được thông tin bản đang cài"
        val archiveCerts = certificates(archive)
        val installedCerts = certificates(installed)
        if (archiveCerts.isEmpty() || archiveCerts != installedCerts) {
            return "Chữ ký APK không khớp với bản đang cài, đã hủy cập nhật"
        }
        return null
    }

    fun installIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun unknownSourcesIntent(context: Context): Intent =
        Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES)
            .setData(Uri.parse("package:${context.packageName}"))

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
        }

    private fun httpError(connection: HttpURLConnection, code: Int): UpdateException = when {
        code == HttpURLConnection.HTTP_NOT_FOUND -> UpdateException(
            "Không tìm thấy bản phát hành nào. Repo có thể chưa public hoặc chưa có release."
        )
        code == 403 || code == 429 -> UpdateException(
            if (connection.getHeaderField("X-RateLimit-Remaining") == "0") {
                "GitHub đang giới hạn số lần kiểm tra, thử lại sau ít phút."
            } else {
                "GitHub từ chối yêu cầu (mã $code), thử lại sau."
            }
        )
        else -> UpdateException("Máy chủ trả lỗi mã $code, thử lại sau.")
    }

    private fun networkError(error: Exception): UpdateException = when (error) {
        is UnknownHostException -> UpdateException("Không có kết nối mạng hoặc không phân giải được máy chủ GitHub.")
        is SocketTimeoutException -> UpdateException("Kết nối tới GitHub quá chậm, thử lại sau.")
        is IOException -> UpdateException("Lỗi mạng khi liên lạc với GitHub: ${error.message}")
        else -> UpdateException("Không kiểm tra được cập nhật: ${error.message}")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun signatureFlags(): Int =
        if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
        else PackageManager.GET_SIGNATURES

    private fun archiveInfo(context: Context, file: File): PackageInfo? =
        context.packageManager.getPackageArchiveInfo(file.absolutePath, signatureFlags())

    private fun installedInfo(context: Context): PackageInfo? = try {
        context.packageManager.getPackageInfo(context.packageName, signatureFlags())
    } catch (error: PackageManager.NameNotFoundException) {
        null
    }

    @Suppress("DEPRECATION")
    private fun versionCode(info: PackageInfo): Long =
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()

    @Suppress("DEPRECATION")
    private fun certificates(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= 28) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        } ?: return emptySet()
        return signatures.map { signature ->
            MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())
                .joinToString("") { "%02x".format(it) }
        }.toSet()
    }
}
