package id.dehos.claude10

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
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

    companion object {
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
                    views.setInt(
                        viewId,
                        "setBackgroundResource",
                        if (limit == null) R.drawable.widget_cell else R.drawable.widget_cell_limit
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
        }

        /** Dipanggil setelah nama akun berubah supaya widget ikut diperbarui. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, Claude10Widget::class.java))
            if (ids.isNotEmpty()) update(context, manager, ids)
        }
    }
}
