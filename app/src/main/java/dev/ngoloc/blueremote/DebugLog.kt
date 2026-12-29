package dev.ngoloc.blueremote

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/**
 * Small bounded local log; export uses the user's persisted folder permission.
 * Writes run on one shared background thread so per-report logging never does
 * file IO on the main thread; the bounded queue drops lines rather than
 * stalling input if the disk cannot keep up.
 */
class DebugLog(private val context: Context) {
    private val preferences = context.getSharedPreferences("debug", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = cachedEnabled ?: preferences.getBoolean("enabled", false).also { cachedEnabled = it }
        set(value) {
            preferences.edit().putBoolean("enabled", value).apply()
            cachedEnabled = value
            write("debug=$value Android=${android.os.Build.VERSION.SDK_INT} model=${android.os.Build.MANUFACTURER}/${android.os.Build.MODEL}")
        }
    private val file get() = File(context.filesDir, "debug.log")
    fun write(message: String) {
        if (!enabled) return
        val at = System.currentTimeMillis()
        val target = file
        writer.execute {
            try {
                synchronized(DebugLog::class.java) {
                    if (target.length() > 512_000) target.writeText("Log rotated\n")
                    val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date(at))
                    target.appendText("$time $message\n")
                }
            } catch (ignored: Exception) {
                // A full or unavailable disk must never take the remote down with the log.
            }
        }
    }
    fun folder(uri: Uri) { preferences.edit().putString("folder", uri.toString()).apply() }
    fun export(): String {
        val saved = preferences.getString("folder", null) ?: return "Chọn thư mục BlueRemote trước"
        return try {
            flush()
            val tree = Uri.parse(saved)
            val root = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            var target: Uri? = null
            context.contentResolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { rows ->
                while (rows.moveToNext()) if (rows.getString(1) in listOf("BlueRemote-debug.txt", "BlueRemote-debug.log.txt", "BlueRemote-debug.log")) {
                    target = DocumentsContract.buildDocumentUriUsingTree(tree, rows.getString(0))
                }
            }
            val destination = target ?: DocumentsContract.createDocument(context.contentResolver, root, "text/plain", "BlueRemote-debug.txt")
                ?: return "Không tạo được log"
            val bytes = synchronized(DebugLog::class.java) { if (file.exists()) file.readBytes() else "Chưa có log".toByteArray() }
            context.contentResolver.openOutputStream(destination, "wt")?.use { it.write(bytes) } ?: return "Không mở được file log"
            "Đã xuất log vào thư mục đã chọn (ghi đè file log có sẵn)"
        } catch (error: Exception) { "Xuất log lỗi: ${error.message}" }
    }
    /** Waits (briefly) for queued lines so an export includes everything written so far. */
    private fun flush() {
        val done = CountDownLatch(1)
        writer.execute { done.countDown() }
        try {
            done.await(2, TimeUnit.SECONDS)
        } catch (ignored: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
    companion object {
        @Volatile private var cachedEnabled: Boolean? = null
        private val writer = ThreadPoolExecutor(
            1, 1, 0L, TimeUnit.MILLISECONDS, LinkedBlockingQueue(512),
            { runnable -> Thread(runnable, "BlueRemote-debug").apply { isDaemon = true } },
            ThreadPoolExecutor.DiscardPolicy()
        )
    }
}
