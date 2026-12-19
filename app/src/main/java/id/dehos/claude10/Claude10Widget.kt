package id.dehos.claude10

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.RemoteViews

/** Widget 10 tombol: ketuk satu tombol untuk langsung membuka akun tersebut. */
class Claude10Widget : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        update(context, appWidgetManager, appWidgetIds)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> refreshAll(context)
            // Alarm hilang saat HP dimatikan; pasang ulang setelah menyala.
            Intent.ACTION_BOOT_COMPLETED -> refreshAll(context)
        }
    }

    companion object {
        const val ACTION_REFRESH = "id.dehos.claude10.REFRESH_WIDGET"
        private const val REFRESH_REQUEST_CODE = 100

        private val SLOT_VIEW_IDS = intArrayOf(
            R.id.slot1, R.id.slot2, R.id.slot3, R.id.slot4, R.id.slot5,
            R.id.slot6, R.id.slot7, R.id.slot8, R.id.slot9, R.id.slot10
        )

        fun update(context: Context, manager: AppWidgetManager, ids: IntArray) {
            val store = AccountStore(context)
            for (widgetId in ids) {
                val views = RemoteViews(context.packageName, R.layout.widget_claude10)
                for (slot in 0 until AccountStore.SLOT_COUNT) {
                    val viewId = SLOT_VIEW_IDS[slot]
                    val limit = store.limitText(slot)
                    views.setTextViewText(
                        viewId,
                        if (limit == null) store.label(slot) else "${store.label(slot)}\n⏳$limit"
                    )

                    val intent = Intent(context, MainActivity::class.java).apply {
                        action = MainActivity.ACTION_OPEN_SLOT
                        putExtra(MainActivity.EXTRA_SLOT, slot)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    val pending = PendingIntent.getActivity(
                        context,
                        slot,
                        intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    views.setOnClickPendingIntent(viewId, pending)
                }
                manager.updateAppWidget(widgetId, views)
            }
            scheduleNextExpiry(context)
        }

        /**
         * Pasang satu pengingat ke jam limit terdekat supaya keterangan ⏳ di widget
         * hilang sendiri saat waktunya tiba (bisa terlambat beberapa menit saat HP hemat daya).
         */
        fun scheduleNextExpiry(context: Context) {
            val store = AccountStore(context)
            val next = (0 until AccountStore.SLOT_COUNT).mapNotNull { store.limitUntil(it) }.minOrNull()
            val alarms = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val intent = Intent(context, Claude10Widget::class.java).apply { action = ACTION_REFRESH }
            val pending = PendingIntent.getBroadcast(
                context,
                REFRESH_REQUEST_CODE,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            if (next == null) {
                alarms.cancel(pending)
            } else {
                val exactAllowed =
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
                if (exactAllowed) {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next + 1000L, pending)
                } else {
                    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next + 1000L, pending)
                }
            }
        }

        /**
         * Dipanggil setelah nama atau limit berubah, dan saat alarm limit berbunyi.
         * Akun yang limitnya baru selesai diberi notifikasi (jika [notify]), widget diperbarui,
         * lalu alarm berikutnya dipasang, juga bila tidak ada widget di layar utama.
         */
        fun refreshAll(context: Context, notify: Boolean = true) {
            val store = AccountStore(context)
            val expired = store.popExpiredLimits()
            if (notify) expired.forEach { LimitNotifier.notifyReady(context, store, it) }

            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, Claude10Widget::class.java))
            if (ids.isNotEmpty()) update(context, manager, ids) else scheduleNextExpiry(context)
        }
    }
}
