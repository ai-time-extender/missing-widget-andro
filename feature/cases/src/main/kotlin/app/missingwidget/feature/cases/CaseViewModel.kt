package app.missingwidget.feature.cases

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.missingwidget.core.data.repo.CaseRepository
import app.missingwidget.core.data.repo.SyncStateRepository
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.CaseDetail
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.WidgetDisplayPolicy
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.time.Clock
import javax.inject.Inject

data class CaseUiState(
    val loading: Boolean = true,
    /** 기기에서 지워졌으면(해제됨) null. 화면은 "이미 내려간 건"으로 닫는다. */
    val card: CaseCard? = null,
    val detail: CaseDetail? = null,
    val photo: File? = null,
    val now: Long = 0L,
    val checkedAt: Long? = null,
    val isDemo: Boolean = false,
)

/** 상세와 "봤어요" 화면이 함께 쓴다. 경로의 id 인자를 읽는다. */
@HiltViewModel
class CaseViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val cases: CaseRepository,
    syncState: SyncStateRepository,
    private val clock: Clock,
) : ViewModel() {
    private val id: String = checkNotNull(savedStateHandle.get<String>("id")) { "case id missing" }
    private val detail = MutableStateFlow<CaseDetail?>(null)

    val state: StateFlow<CaseUiState> = combine(cases.observeCase(id), detail, syncState.state) { card, d, sync ->
        val now = clock.millis()
        // 하루 넘게 새 자료를 못 받았으면 이미 찾은 사람일 수 있어 위젯·잠금화면과 같이 사진을 가린다.
        val hidePhoto = WidgetDisplayPolicy.photosExpired(sync.lastSuccessAt, now)
        CaseUiState(
            loading = false,
            card = card,
            detail = d?.takeIf { card != null },
            photo = card?.takeIf { !hidePhoto }?.let { cases.photoFile(it.id, PhotoSize.LARGE) },
            now = now,
            checkedAt = sync.lastSuccessAt,
            isDemo = cases.isDemo,
        )
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CaseUiState())

    init {
        viewModelScope.launch {
            // 상세 문구는 서버에서 받는다. 실패하면 카드 정보만 보여 준다.
            detail.value = runCatching { cases.detail(id) }.getOrNull()
        }
    }
}
