package app.missingwidget.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import app.missingwidget.core.model.SyncReason
import app.missingwidget.core.sync.SyncEntryPoint

class NearbyWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NearbyWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // 먼저 기기에 있는 것으로 그리고, 새 정보는 동기화가 끝나면 다시 그린다.
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        SyncEntryPoint.get(context).scheduler().requestSync(SyncReason.WIDGET_UPDATE)
    }
}
