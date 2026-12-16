package id.dehos.claude10

import android.app.TimePickerDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.util.Calendar

/** Halaman pengelolaan: ganti nama akun dan tandai akun yang sedang limit. */
class ManagementActivity : AppCompatActivity() {

    private lateinit var store: AccountStore
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AccountStore(this)

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#1F1E1D"))
            addView(list)
        }
        setContentView(scroll)

        ViewCompat.setOnApplyWindowInsetsListener(scroll) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
    }

    override fun onResume() {
        super.onResume()
        render() // limit yang sudah lewat otomatis kembali "Siap dipakai"
    }

    private fun render() {
        list.removeAllViews()
        list.addView(TextView(this).apply {
            text = "Kelola akun"
            setTextColor(Color.WHITE)
            textSize = 20f
            setPadding(dp(4), dp(4), dp(4), dp(12))
        })
        for (slot in 0 until AccountStore.SLOT_COUNT) {
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
            list.addView(buildCard(slot), params)
        }
    }

    private fun buildCard(slot: Int): View {
        val limitText = store.limitText(slot)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.parseColor(if (limitText == null) "#2B2A29" else "#3D2B2B"))
            }
        }

        card.addView(TextView(this).apply {
            text = "${slot + 1}. ${store.label(slot)}"
            setTextColor(Color.WHITE)
            textSize = 16f
        })
        card.addView(TextView(this).apply {
            text = if (limitText == null) "Siap dipakai" else "Limit sampai $limitText"
            setTextColor(Color.parseColor(if (limitText == null) "#8FD19E" else "#F0A08A"))
            textSize = 13f
            setPadding(0, dp(2), 0, dp(8))
        })

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(makeButton("Buka") { openAccount(slot) })
        buttons.addView(makeButton("Nama") { showRenameDialog(slot) })
        buttons.addView(makeButton(if (limitText == null) "Tandai limit" else "Ubah jam") {
            showLimitPicker(slot)
        })
        if (limitText != null) {
            buttons.addView(makeButton("Hapus limit") {
                store.setLimitUntil(slot, null)
                changed()
            })
        }
        card.addView(buttons)
        return card
    }

    private fun makeButton(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 12f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(6), dp(8), dp(6), dp(8))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { marginEnd = dp(4) }
        }

    private fun openAccount(slot: Int) {
        val intent = Intent(this, MainActivity::class.java).apply {
            action = MainActivity.ACTION_OPEN_SLOT
            putExtra(MainActivity.EXTRA_SLOT, slot)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        startActivity(intent)
        finish()
    }

    private fun showRenameDialog(slot: Int) {
        val input = EditText(this).apply {
            setText(store.label(slot))
            setSelection(text.length)
            setSingleLine()
            filters = arrayOf(InputFilter.LengthFilter(AccountStore.MAX_LABEL))
        }
        val holder = FrameLayout(this).apply {
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(input)
        }
        AlertDialog.Builder(this)
            .setTitle("Nama untuk akun ${slot + 1}")
            .setMessage("Kosongkan untuk kembali ke nama bawaan.")
            .setView(holder)
            .setPositiveButton("Simpan") { _, _ ->
                store.setLabel(slot, input.text.toString())
                changed()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    /** Pilih jam akun bisa dipakai lagi. Jika jam sudah lewat hari ini, dianggap besok. */
    private fun showLimitPicker(slot: Int) {
        val start = Calendar.getInstance().apply {
            val existing = store.limitUntil(slot)
            if (existing != null) timeInMillis = existing else add(Calendar.HOUR_OF_DAY, 5)
        }
        TimePickerDialog(
            this,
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
                changed()
            },
            start.get(Calendar.HOUR_OF_DAY),
            start.get(Calendar.MINUTE),
            true
        ).apply {
            setTitle("Akun ${slot + 1} bisa dipakai lagi jam")
            show()
        }
    }

    private fun changed() {
        render()
        Claude10Widget.refreshAll(this)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
