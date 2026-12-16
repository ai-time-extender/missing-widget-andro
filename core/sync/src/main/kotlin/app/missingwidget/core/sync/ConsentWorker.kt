package app.missingwidget.core.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.missingwidget.core.data.api.MissingApi
import app.missingwidget.core.model.ConsentKind
import app.missingwidget.core.model.ConsentRecord
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * 동의·철회 기록을 서버에 남긴다(설치 ID, 약관 버전, 시각만). 오프라인이면 연결될 때 다시 보낸다.
 * 위치 정보사업자 신고에 따른 기록 보관 의무를 위해 기기와 서버 양쪽에 남긴다.
 */
@HiltWorker
class ConsentWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val api: MissingApi,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val installId = inputData.getString(KEY_INSTALL_ID) ?: return Result.failure()
        val terms = inputData.getString(KEY_TERMS) ?: return Result.failure()
        val granted = inputData.getBoolean(KEY_GRANTED, false)
        val at = inputData.getLong(KEY_AT, 0L)
        val kinds = inputData.getString(KEY_KINDS).orEmpty().split(',').mapNotNull { runCatching { ConsentKind.valueOf(it) }.getOrNull() }
        return runCatching {
            kinds.forEach { api.recordConsent(ConsentRecord(installId, it, terms, granted, at)) }
        }.fold(
            onSuccess = { Result.success() },
            onFailure = { if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure() },
        )
    }

    companion object {
        private const val KEY_INSTALL_ID = "installId"
        private const val KEY_TERMS = "terms"
        private const val KEY_GRANTED = "granted"
        private const val KEY_AT = "at"
        private const val KEY_KINDS = "kinds"
        private const val MAX_ATTEMPTS = 20

        fun enqueue(context: Context, installId: String, terms: String, granted: Boolean, at: Long, kinds: List<ConsentKind>) {
            val request = OneTimeWorkRequestBuilder<ConsentWorker>()
                .setInputData(
                    workDataOf(
                        KEY_INSTALL_ID to installId,
                        KEY_TERMS to terms,
                        KEY_GRANTED to granted,
                        KEY_AT to at,
                        KEY_KINDS to kinds.joinToString(",") { it.name },
                    ),
                )
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
