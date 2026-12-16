package app.missingwidget.core.sync

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.missingwidget.core.model.LocationMode
import app.missingwidget.core.model.SyncReason
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 재부팅이나 앱 업데이트 뒤에는 위치 요청이 풀리므로 다시 건다. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val entry = SyncEntryPoint.get(context)
        val pending = goAsync()
        scope.launch {
            try {
                val settings = entry.settings().current()
                if (!settings.onboarded) return@launch
                if (settings.locationMode == LocationMode.CURRENT && settings.consentedAt != null) entry.locationTracker().start()
                entry.scheduler().schedulePeriodic()
                entry.scheduler().requestSync(SyncReason.BOOT)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
