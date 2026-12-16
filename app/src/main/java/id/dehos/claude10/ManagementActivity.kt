package id.dehos.claude10

import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/** Halaman pengelolaan: buka akun, ganti nama, dan tandai akun yang sedang limit. */
class ManagementActivity : AppCompatActivity() {

    private lateinit var store: AccountStore
    private lateinit var list: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    // Sisa waktu limit diperbarui tiap 30 detik selama halaman ini terbuka.
    private val tick = Runnable {
        if ((0 until AccountStore.SLOT_COUNT).any { store.limitUntil(it) != null }) render()
        scheduleTick()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = AccountStore(this)

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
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
        scheduleTick()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(tick)
    }

    private fun scheduleTick() {
        handler.removeCallbacks(tick)
        handler.postDelayed(tick, 30_000L)
    }

    private fun render() {
        list.removeAllViews()
        list.addView(TextView(this).apply {
            text = "Kelola akun"
            setTextColor(Color.WHITE)
            textSize = 24f
            typeface = Typeface.DEFAULT_BOLD
        })
        list.addView(TextView(this).apply {
            text = "Ketuk kartu untuk membuka akun"
            setTextColor(Color.parseColor("#A8A5A0"))
            textSize = 13f
            setPadding(0, dp(4), 0, dp(16))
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
        val remaining = store.limitRemainingText(slot)
        val limited = limitText != null && remaining != null

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(10), dp(12))
            background = RippleDrawable(
                ColorStateList.valueOf(0x33FFFFFF),
                GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(Color.parseColor("#2B2A29"))
                },
                null
            )
            isClickable = true
            setOnClickListener { openAccount(slot) }
        }

        card.addView(TextView(this).apply {
            text = "${slot + 1}"
            setTextColor(Color.WHITE)
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#D97757"))
            }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
        })

        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(8), 0)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        texts.addView(TextView(this).apply {
            text = store.label(slot)
            setTextColor(Color.WHITE)
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            maxLines = 1
        })
        texts.addView(TextView(this).apply {
            text = if (limited) "Limit sampai $limitText · $remaining" else "Siap dipakai"
            setTextColor(Color.parseColor("#A8A5A0"))
            textSize = 12.5f
            setPadding(0, dp(2), 0, 0)
        })
        card.addView(texts)

        card.addView(iconButton("✎", "Ganti nama") {
            AccountDialogs.rename(this, store, slot) { render() }
        })
        card.addView(iconButton("⏳", if (limited) "Ubah jam limit" else "Tandai limit") {
            AccountDialogs.pickLimit(this, store, slot) { render() }
        })
        if (limited) {
            card.addView(iconButton("✕", "Hapus limit") {
                AccountDialogs.clearLimit(this, store, slot) { render() }
            })
        }
        return card
    }

    private fun iconButton(glyph: String, description: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = glyph
            contentDescription = description
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#3A3938"))
            }
            isClickable = true
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)).apply { marginStart = dp(6) }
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

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
