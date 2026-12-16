package id.dehos.claude10

import android.content.Context

/**
 * Menyimpan data ringan per akun (nama tampilan dan halaman terakhir).
 * Data login (cookie, storage) disimpan oleh WebView di profil masing-masing.
 */
class AccountStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("claude10_accounts", Context.MODE_PRIVATE)

    fun label(slot: Int): String =
        prefs.getString("label_$slot", null) ?: "Akun ${slot + 1}"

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

    var lastSlot: Int
        get() = prefs.getInt("last_slot", 0).coerceIn(0, SLOT_COUNT - 1)
        set(value) {
            prefs.edit().putInt("last_slot", value).apply()
        }

    companion object {
        const val SLOT_COUNT = 10
        const val MAX_LABEL = 12

        /** Nama profil WebView: akun1 .. akun10 (hanya huruf dan angka). */
        fun profileName(slot: Int): String = "akun${slot + 1}"
    }
}
