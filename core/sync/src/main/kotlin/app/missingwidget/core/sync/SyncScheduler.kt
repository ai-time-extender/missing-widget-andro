package app.missingwidget.core.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import app.missingwidget.core.model.ChangeSignal
import app.missingwidget.core.model.SyncReason
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncScheduler @Inject constructor(@ApplicationContext private val context: Context) {
    private val work get() = WorkManager.getInstance(context)
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** 일회성 동기화. 고유 작업 뒤에 이어 붙여 두 번 동시에 돌지 않게 한다. */
    fun requestSync(reason: SyncReason, signal: ChangeSignal? = null) {
        val data = workDataOf(
            SyncWorker.KEY_REASON to reason.name,
            SyncWorker.KEY_SIGNAL to signal?.let { Json.encodeToString(ChangeSignal.serializer(), it) },
        )
        // 삭제만 있는 신호는 네트워크 없이도 바로 지울 수 있어야 한다.
        val needsNetwork = !(reason == SyncReason.FCM && signal != null && signal.removed.isNotEmpty() && signal.added.isEmpty())
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(data)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .apply { if (needsNetwork) setConstraints(network) }
            .build()
        work.enqueueUniqueWork(UNIQUE_SYNC, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** 15분 주기 보충 작업. 신호를 놓친 기기를 메운다. */
    fun schedulePeriodic(minutes: Long = 15) {
        val request = PeriodicWorkRequestBuilder<SyncWorker>(minutes, TimeUnit.MINUTES)
            .setInputData(workDataOf(SyncWorker.KEY_REASON to SyncReason.PERIODIC.name))
            .setConstraints(network)
            .build()
        work.enqueueUniquePeriodicWork(UNIQUE_PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun scheduleSearchingExpiry(delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(workDataOf(SyncWorker.KEY_REASON to SyncReason.SEARCHING_EXPIRED.name))
            .setInitialDelay(delayMs.coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .build()
        work.enqueueUniqueWork(UNIQUE_EXPIRY, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancelAll() {
        work.cancelUniqueWork(UNIQUE_SYNC)
        work.cancelUniqueWork(UNIQUE_PERIODIC)
        work.cancelUniqueWork(UNIQUE_EXPIRY)
    }

    private companion object {
        const val UNIQUE_SYNC = "sync"
        const val UNIQUE_PERIODIC = "sync-periodic"
        const val UNIQUE_EXPIRY = "searching-expiry"
    }
}
