package id.dehos.claude10

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.io.OutputStream

/** Menyimpan file unduhan ke folder Download. */
object FileSaver {

    fun cleanName(name: String?, mime: String): String {
        var n = (name ?: "").substringAfterLast('/')
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
        if (n.isEmpty()) n = "unduhan"
        if (!n.contains('.')) {
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime.substringBefore(';'))
            if (ext != null) n = "$n.$ext"
        }
        return n
    }

    /** Menulis lewat [writer]; mengembalikan lokasi file untuk ditampilkan ke pengguna. */
    fun save(context: Context, name: String, mime: String, writer: (OutputStream) -> Unit): String {
        val cleanMime = mime.substringBefore(';').ifEmpty { "application/octet-stream" }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, cleanMime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("tidak bisa membuat file")
            try {
                resolver.openOutputStream(uri)?.use(writer)
                    ?: throw IllegalStateException("tidak bisa menulis file")
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
            return "Download/$name"
        }
        // Android 8-9: tanpa izin tambahan, simpan di folder khusus aplikasi.
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: throw IllegalStateException("penyimpanan tidak tersedia")
        File(dir, name).outputStream().use(writer)
        return "Android/data/${context.packageName}/files/Download/$name"
    }
}

/**
 * Skrip yang dipasang di setiap halaman (termasuk iframe artefak) untuk menangkap unduhan
 * blob:/data: dan mengirimnya ke aplikasi lewat objek Android10.
 */
object DownloadScript {
    const val BRIDGE_NAME = "Android10"

    val JS = """
(function () {
  if (window.__c10save) return;
  function send(name, mime, dataUrl) {
    try {
      Android10.postMessage(JSON.stringify({ name: name, mime: mime, data: dataUrl }));
    } catch (e) {}
  }
  function save(url, name) {
    fetch(url).then(function (r) { return r.blob(); }).then(function (b) {
      var fr = new FileReader();
      fr.onloadend = function () {
        send(name || 'unduhan', b.type || 'application/octet-stream', fr.result);
      };
      fr.readAsDataURL(b);
    }).catch(function () {});
  }
  function isLocal(href) {
    return href.indexOf('blob:') === 0 || href.indexOf('data:') === 0;
  }
  window.__c10save = save;
  var origClick = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    var href = this.href || '';
    if (this.hasAttribute('download') && isLocal(href)) {
      save(href, this.getAttribute('download'));
      return;
    }
    return origClick.apply(this, arguments);
  };
  document.addEventListener('click', function (e) {
    var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;
    if (!a) return;
    var href = a.href || '';
    if (isLocal(href)) {
      e.preventDefault();
      e.stopPropagation();
      save(href, a.getAttribute('download'));
    }
  }, true);
})();
""".trimIndent()
}
