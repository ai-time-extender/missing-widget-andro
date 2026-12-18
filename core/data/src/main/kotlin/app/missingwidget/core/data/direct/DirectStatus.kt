package app.missingwidget.core.data.direct

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 안전Dream 직접 받기의 상태. 설정 화면에 그대로 보여 문제를 찾는 데 쓴다.
 * 건수와 항목 이름만 담고, 이름·주소 같은 개인 정보는 담지 않는다.
 */
@Serializable
data class DirectStatus(
    val lastAttemptAt: Long? = null,
    val lastSuccessAt: Long? = null,
    val received: Int = 0,
    val alerts: Int = 0,
    val skipped: Int = 0,
    val located: Int = 0,
    val notLocated: Int = 0,
    val withPhoto: Int = 0,
    val photoOk: Int = 0,
    val photoFail: Int = 0,
    val lastPhotoError: String? = null,
    val lastError: String? = null,
    val alertError: String? = null,
    val fields: List<String> = emptyList(),
    val geocoderAvailable: Boolean = true,
    /** 자료를 일부만 확인했으면 그 이유(경보 실패, 목록 누락, 위치 못 찾음 등). */
    val partialReason: String? = null,
)

/** DIRECT: 안전Dream에 직접(개인 테스트, 키 있음). RELAY: 중계에서 받기(배포판, 키 없음). */
enum class DataMode { DEMO, DIRECT, RELAY, SERVER }

/** 화면이 지금 어떤 자료로 도는지 알 수 있게 한다. */
class DataSourceInfo(
    val mode: DataMode,
    val status: StateFlow<DirectStatus>,
    /** 다음 동기화 때 30분 캐시를 무시하고 새로 받게 한다. */
    val invalidate: () -> Unit = {},
    /** 받아 둔 목록·동네 좌표·상태를 메모리와 파일에서 모두 지운다(전체 삭제). */
    val clearCache: suspend () -> Unit = {},
)

@Singleton
class DirectStatusStore @Inject constructor(@ApplicationContext context: Context) {
    private val file = File(context.noBackupFilesDir, "direct/status.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val state = MutableStateFlow(load())

    val status: StateFlow<DirectStatus> = state.asStateFlow()

    @Synchronized
    fun update(transform: (DirectStatus) -> DirectStatus) {
        val next = transform(state.value)
        state.value = next
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(json.encodeToString(DirectStatus.serializer(), next))
        }
    }

    @Synchronized
    fun reset() {
        state.value = DirectStatus()
        file.delete()
    }

    private fun load(): DirectStatus =
        runCatching { json.decodeFromString(DirectStatus.serializer(), file.readText()) }.getOrDefault(DirectStatus())
}
