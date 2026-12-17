package id.dehos.claude10

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.JavascriptInterface
import java.io.File

/**
 * Menyimpan file hasil unduhan `blob:` (mis. export PPTX) ke folder Download.
 * Hanya dipasang di browser Tes, supaya situs lain tidak bisa memanggilnya.
 */
class DownloadBridge(
    private val context: Context,
    private val onResult: (String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())

    @JavascriptInterface
    fun save(name: String, mime: String, dataUrl: String) {
        try {
            val comma = dataUrl.indexOf(',')
            require(comma >= 0) { "data tidak valid" }
            val bytes = Base64.decode(dataUrl.substring(comma + 1), Base64.DEFAULT)
            val safeName = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifEmpty { "unduhan" }
            val where = write(safeName, mime, bytes)
            main.post { onResult("Tersimpan: $where") }
        } catch (e: Exception) {
            main.post { onResult("Gagal menyimpan file: ${e.message}") }
        }
    }

    private fun write(name: String, mime: String, bytes: ByteArray): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("tidak bisa membuat file")
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: throw IllegalStateException("tidak bisa menulis file")
            return "Download/$name"
        }
        // Android 8-9: tanpa izin tambahan, simpan di folder khusus aplikasi.
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: throw IllegalStateException("penyimpanan tidak tersedia")
        File(dir, name).writeBytes(bytes)
        return "Android/data/${context.packageName}/files/Download/$name"
    }
}
