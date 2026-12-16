package app.missingwidget.core.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.missingwidget.core.model.ChangeSignal
import app.missingwidget.core.model.SyncReason
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.serialization.json.Json

@HiltWorker
class SyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val engine: SyncEngine,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val reason = inputData.getString(KEY_REASON)
            ?.let { runCatching { SyncReason.valueOf(it) }.getOrNull() }
            ?: SyncReason.PERIODIC
        val signal = inputData.getString(KEY_SIGNAL)
            ?.let { runCatching { Json.decodeFromString(ChangeSignal.serializer(), it) }.getOrNull() }

        return when (engine.sync(reason, signal)) {
            SyncResult.Success -> Result.success()
            SyncResult.Retry -> if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_REASON = "reason"
        const val KEY_SIGNAL = "signal"
        private const val MAX_ATTEMPTS = 5
    }
}
