package id.dehos.claude10

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Menyimpan data ringan per akun (nama tampilan dan halaman terakhir).
 * Data login (cookie, storage) disimpan oleh WebView di profil masing-masing.
 */
class AccountStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("claude10_accounts", Context.MODE_PRIVATE)

    fun label(slot: Int): String =
        if (slot == TEST_SLOT) "Tes" else prefs.getString("label_$slot", null) ?: "Akun ${slot + 1}"

    fun setLabel(slot: Int, value: String) {
        val clean = value.trim().take(MAX_LABEL)
        prefs.edit().apply {
            if (clean.isEmpty()) remove("label_$slot") else putString("label_$slot", clean)
        }.apply()
    }

    fun url(slot: Int): String? = prefs.getString("url_$slot", null)

    fun setUrl(slot: Int, value: String?) {
        prefs.edit().apply {
            if (value == null) remove("url_$slot") else putString("url_$slot", value)
        }.apply()
    }

    /** Waktu (epoch ms) akun boleh dipakai lagi; null jika tidak sedang limit atau sudah lewat. */
    fun limitUntil(slot: Int): Long? {
        val t = prefs.getLong("limit_$slot", 0L)
        return if (t > System.currentTimeMillis()) t else null
    }

    fun setLimitUntil(slot: Int, value: Long?) {
        prefs.edit().apply {
            if (value == null) remove("limit_$slot") else putLong("limit_$slot", value)
        }.apply()
    }

    /**
     * Slot yang jam limitnya sudah lewat. Penandanya dihapus sehingga setiap limit
     * hanya dilaporkan satu kali (untuk notifikasi).
     */
    fun popExpiredLimits(): List<Int> {
        val now = System.currentTimeMillis()
        val expired = mutableListOf<Int>()
        val editor = prefs.edit()
        for (slot in 0 until SLOT_COUNT) {
            val t = prefs.getLong("limit_$slot", 0L)
            if (t in 1..now) {
                expired.add(slot)
                editor.remove("limit_$slot")
            }
        }
        editor.apply()
        return expired
    }

    /** Teks seperti "14:30" atau "Besok 02:15"; null jika tidak sedang limit. */
    fun limitText(slot: Int): String? {
        val t = limitUntil(slot) ?: return null
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(t))
        val dayFormat = SimpleDateFormat("yyyyMMdd", Locale.US)
        val sameDay = dayFormat.format(Date(t)) == dayFormat.format(Date())
        return if (sameDay) time else "Besok $time"
    }

    /** Sisa waktu limit dalam teks, mis. "2 jam 10 menit lagi"; null jika tidak limit. */
    fun limitRemainingText(slot: Int): String? {
        val t = limitUntil(slot) ?: return null
        val minutes = ((t - System.currentTimeMillis()) / 60000L).toInt() + 1
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h > 0 && m > 0 -> "$h jam $m menit lagi"
            h > 0 -> "$h jam lagi"
            else -> "$m menit lagi"
        }
    }

    var lastSlot: Int
        get() = prefs.getInt("last_slot", 0).coerceIn(0, TOTAL_SLOTS - 1)
        set(value) {
            prefs.edit().putInt("last_slot", value).apply()
        }

    companion object {
        /** Jumlah akun Claude. */
        const val SLOT_COUNT = 10

        /** Browser ke-11 khusus tes halaman (bukan akun Claude). */
        const val TEST_SLOT = 10
        const val TOTAL_SLOTS = 11
        const val MAX_LABEL = 12

        /** Nama profil WebView: akun1 .. akun10 dan tes (hanya huruf dan angka). */
        fun profileName(slot: Int): String =
            if (slot == TEST_SLOT) "tes" else "akun${slot + 1}"
    }
}
