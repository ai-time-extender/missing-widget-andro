package app.missingwidget.core.sync.location

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.missingwidget.core.model.LatLng
import app.missingwidget.core.model.LocationMode
import app.missingwidget.core.model.LocationPolicy
import app.missingwidget.core.model.SyncReason
import app.missingwidget.core.model.coarse
import app.missingwidget.core.sync.SyncEntryPoint
import com.google.android.gms.location.LocationResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 1km 이상 이동했을 때 시스템이 넘겨주는 위치를 받아 마지막 위치를 덮어쓰고 동기화를 예약한다. */
class LocationUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val location = LocationResult.extractResult(intent)?.lastLocation ?: return
        val entry = SyncEntryPoint.get(context)
        val pending = goAsync()
        scope.launch {
            try {
                val settings = entry.settings()
                val current = settings.current()
                if (current.locationMode != LocationMode.CURRENT) return@launch
                val point = LatLng(location.latitude, location.longitude).coarse()
                settings.saveLocation(point, entry.clock().millis())
                if (LocationPolicy.movedEnough(current.lastNearbyPoint, point)) {
                    entry.scheduler().requestSync(SyncReason.LOCATION_MOVED)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION = "app.missingwidget.action.LOCATION_UPDATE"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
