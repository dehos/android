package id.dehos.claude10

import android.Manifest
import android.app.Activity
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.InputFilter
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import java.util.Calendar

/** Dialog yang dipakai bersama oleh layar utama dan halaman Kelola akun. */
object AccountDialogs {

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun rename(context: Context, store: AccountStore, slot: Int, onDone: () -> Unit) {
        val input = EditText(context).apply {
            setText(store.label(slot))
            setSelection(text.length)
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(AccountStore.MAX_LABEL))
        }
        val holder = FrameLayout(context).apply {
            setPadding(dp(context, 20), dp(context, 8), dp(context, 20), 0)
            addView(input)
        }
        AlertDialog.Builder(context)
            .setTitle("Nama untuk akun ${slot + 1}")
            .setMessage("Kosongkan untuk kembali ke nama bawaan.")
            .setView(holder)
            .setPositiveButton("Simpan") { _, _ ->
                store.setLabel(slot, input.text.toString())
                Claude10Widget.refreshAll(context)
                onDone()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    /** Pilih jam akun bisa dipakai lagi. Jika jam sudah lewat hari ini, dianggap besok. */
    fun pickLimit(context: Context, store: AccountStore, slot: Int, onDone: () -> Unit) {
        val start = Calendar.getInstance().apply {
            val existing = store.limitUntil(slot)
            if (existing != null) timeInMillis = existing else add(Calendar.HOUR_OF_DAY, 5)
        }
        TimePickerDialog(
            context,
            { _, hour, minute ->
                val target = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (target.timeInMillis <= System.currentTimeMillis()) {
                    target.add(Calendar.DAY_OF_YEAR, 1)
                }
                store.setLimitUntil(slot, target.timeInMillis)
                requestNotificationPermission(context)
                Claude10Widget.refreshAll(context)
                onDone()
            },
            start.get(Calendar.HOUR_OF_DAY),
            start.get(Calendar.MINUTE),
            true
        ).apply {
            setTitle("${store.label(slot)} bisa dipakai lagi jam")
            show()
        }
    }

    /** Android 13+: minta izin notifikasi saat pertama kali menandai limit. */
    private fun requestNotificationPermission(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val activity = context as? Activity ?: return
        if (ContextCompat.checkSelfPermission(activity, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(
                activity, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 10
            )
        }
    }

    fun clearLimit(context: Context, store: AccountStore, slot: Int, onDone: () -> Unit) {
        store.setLimitUntil(slot, null)
        Claude10Widget.refreshAll(context)
        onDone()
    }
}
