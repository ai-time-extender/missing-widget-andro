package app.missingwidget.feature.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.missingwidget.core.data.direct.DataMode
import app.missingwidget.core.data.direct.DirectStatus
import app.missingwidget.core.model.LocationMode
import app.missingwidget.core.model.PlaceSlot
import app.missingwidget.core.model.RestoreMode
import app.missingwidget.core.model.UserSettings
import app.missingwidget.core.ui.AppLinks
import app.missingwidget.core.ui.ChoiceChips
import app.missingwidget.core.ui.MwColors
import app.missingwidget.core.ui.MwScreen
import app.missingwidget.core.ui.SectionTitle
import app.missingwidget.core.ui.SourceFooter
import app.missingwidget.core.ui.SurfaceCard

private enum class Confirm { Withdraw, DeleteAll }

/** 시안 "6. 설정". */
@Composable
fun SettingsScreen(
    onBack: (() -> Unit)?,
    onNeedLocationConsent: () -> Unit,
    onReset: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val s = state.settings
    val context = LocalContext.current
    var editing by rememberSaveable { mutableStateOf<PlaceSlot?>(null) }
    var confirm by rememberSaveable { mutableStateOf<Confirm?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { viewModel.pickedRestoreImage(it) }

    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }

    MwScreen(title = "설정", onBack = onBack) {
        SectionTitle("위치")
        SurfaceCard {
            ChoiceChips(
                options = LocationMode.entries,
                selected = s.locationMode,
                label = { if (it == LocationMode.CURRENT) "현재 위치 따라가기" else "저장한 동네만" },
                onSelect = { if (!viewModel.setMode(it)) onNeedLocationConsent() },
            )
            Text(
                if (s.locationMode == LocationMode.CURRENT) {
                    "1km 넘게 움직이면 근처를 다시 확인해요. 위치를 쓸 수 없을 때는 저장한 동네를 보여 줘요."
                } else {
                    "저장한 동네 주변만 보여 줘요. 기기 위치는 쓰지 않아요."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MwColors.Muted,
            )
            if (s.locationMode == LocationMode.CURRENT && !state.hasBackground) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "'항상 허용'이 꺼져 있어 위젯이 늦게 바뀔 수 있어요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MwColors.NowText,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }) { Text("설정 열기") }
                }
            }
        }

        SectionTitle("저장한 동네 (최대 ${UserSettings.MAX_SAVED_PLACES}곳)")
        SurfaceCard {
            PlaceSlot.entries.forEachIndexed { index, slot ->
                if (index > 0) HorizontalDivider(color = MwColors.Line)
                val place = s.savedPlaces.firstOrNull { it.slot == slot }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(slot.label, style = MaterialTheme.typography.bodySmall, color = MwColors.Subtle, modifier = Modifier.width(48.dp))
                    Text(
                        place?.label ?: "정하지 않음",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (place != null) MwColors.Ink else MwColors.Subtle,
                        modifier = Modifier.weight(1f),
                    )
                    if (place != null) TextButton(onClick = { viewModel.removePlace(slot) }) { Text("지우기", color = MwColors.Muted) }
                    TextButton(onClick = { editing = slot }) { Text(if (place != null) "바꾸기" else "정하기") }
                }
            }
        }

        SectionTitle("보여줄 반경")
        ChoiceChips(
            options = UserSettings.RADIUS_OPTIONS_KM,
            selected = s.radiusKm,
            label = { "${it}km" },
            onSelect = viewModel::setRadius,
        )

        SectionTitle("잠금화면 카드")
        SurfaceCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("잠금화면에 근처 카드 띄우기", style = MaterialTheme.typography.bodyMedium, color = MwColors.Ink)
                    Text("하루 최대 6번 바뀌어요", style = MaterialTheme.typography.labelSmall, color = MwColors.Subtle)
                }
                Switch(checked = s.lockscreenEnabled, onCheckedChange = viewModel::setLockscreen)
            }
            // 잠금화면 시계는 시스템이 그린다. 가운데 큰 시계를 쓰는 폰(픽셀 등)은 사진을 가릴 수 있다.
            Text(
                "시계가 사진을 가리면 폰 설정에서 잠금화면 시계를 '작게'로 바꿔 주세요. " +
                    "(픽셀: 배경화면 및 스타일 → 잠금 화면 → 시계 크기)",
                style = MaterialTheme.typography.labelSmall,
                color = MwColors.Subtle,
            )
            HorizontalDivider(color = MwColors.Line)
            Text("끌 때 되돌릴 배경", style = MaterialTheme.typography.bodySmall, color = MwColors.Subtle)
            RestoreOption("홈 화면 배경과 같게", s.restoreMode == RestoreMode.MATCH_HOME) { viewModel.setRestoreMode(RestoreMode.MATCH_HOME) }
            RestoreOption(
                if (state.hasRestoreImage) "내가 고른 이미지로 (다시 고르기)" else "내가 고른 이미지로",
                s.restoreMode == RestoreMode.PICKED_IMAGE,
            ) {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }

        SectionTitle("자료")
        DataSourceCard(state.dataMode, state.direct, onRefetch = viewModel::refetchNow)

        SectionTitle("개인정보")
        SurfaceCard {
            if (s.consentedAt != null) {
                Text(
                    "위치 동의 철회",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MwColors.Ink,
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { confirm = Confirm.Withdraw }.padding(vertical = 6.dp),
                )
                HorizontalDivider(color = MwColors.Line)
            }
            Text(
                "이 기기의 모든 데이터 삭제",
                style = MaterialTheme.typography.bodyMedium,
                color = MwColors.Destructive,
                modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { confirm = Confirm.DeleteAll }.padding(vertical = 6.dp),
            )
        }
        SectionTitle("앱 정보")
        SurfaceCard {
            LinkRow("개인정보처리방침") { openLink(context, AppLinks.PRIVACY_POLICY) }
            HorizontalDivider(color = MwColors.Line)
            LinkRow("자료 원본 보기: 경찰청 안전Dream") { openLink(context, AppLinks.SAFE182) }
            HorizontalDivider(color = MwColors.Line)
            Text(
                AppLinks.NOT_GOVERNMENT,
                style = MaterialTheme.typography.bodySmall,
                color = MwColors.Muted,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        SourceFooter("자료 출처: 경찰청 안전Dream · 버전 ${appVersion()}")
        Spacer(Modifier.height(20.dp))
    }

    editing?.let { slot ->
        DongPicker(
            slot = slot,
            search = state.dongSearch,
            address = state.addressSearch,
            addressAvailable = state.addressAvailable,
            onQuery = viewModel::search,
            onAddressSearch = viewModel::searchAddress,
            onPick = { dong -> viewModel.savePlace(slot, dong); viewModel.clearAddressSearch(); editing = null },
            onDismiss = { viewModel.clearAddressSearch(); editing = null },
        )
    }

    when (confirm) {
        Confirm.Withdraw -> ConfirmDialog(
            title = "위치 동의를 철회할까요?",
            body = "위치 요청을 멈추고 기기에 남은 위치 값과 근처 카드를 지워요. 저장한 동네가 있으면 그 주변만 보여 줘요.",
            action = "철회",
            onConfirm = { viewModel.withdrawConsent(); confirm = null },
            onDismiss = { confirm = null },
        )
        Confirm.DeleteAll -> ConfirmDialog(
            title = "모든 데이터를 지울까요?",
            body = "카드, 사진, 설정, 저장한 동네를 모두 지우고 잠금화면을 되돌려요. 처음 설치한 상태가 돼요.",
            action = "모두 삭제",
            onConfirm = { confirm = null; viewModel.deleteAll(onReset) },
            onDismiss = { confirm = null },
        )
        null -> Unit
    }
}

@Composable
private fun DataSourceCard(mode: DataMode, status: DirectStatus, onRefetch: () -> Unit) {
    SurfaceCard {
        when (mode) {
            DataMode.DEMO -> Text("예시 데이터로 돌고 있어요. 실제 실종자가 아니에요.", style = MaterialTheme.typography.bodySmall, color = MwColors.Muted)
            DataMode.SERVER -> Text("서버에서 받고 있어요.", style = MaterialTheme.typography.bodySmall, color = MwColors.Muted)
            DataMode.DIRECT, DataMode.RELAY -> {
                if (mode == DataMode.DIRECT) {
                    Text("안전Dream에서 직접 받는 개인 테스트용 빌드예요. 이 앱은 다른 사람에게 주지 마세요.", style = MaterialTheme.typography.bodySmall, color = MwColors.Ink)
                } else {
                    Text("경찰청 자료를 30분마다 모아 두는 곳에서 받고 있어요.", style = MaterialTheme.typography.bodySmall, color = MwColors.Ink)
                }
                StatusLine("마지막 성공", status.lastSuccessAt?.let(::stamp) ?: "아직 없음")
                StatusLine("마지막 시도", status.lastAttemptAt?.let(::stamp) ?: "아직 없음")
                StatusLine("받은 건수", "${status.received}건 (실종경보 ${status.alerts}건, 건너뜀 ${status.skipped}건)")
                StatusLine("위치 확인", "${status.located}건 · 못 함 ${status.notLocated}건")
                StatusLine("사진", "정보 있음 ${status.withPhoto}건 · 받음 ${status.photoOk} · 실패 ${status.photoFail}")
                status.lastPhotoError?.let { StatusLine("사진 오류", it) }
                status.lastError?.let { StatusLine("오류", it, error = true) }
                status.alertError?.let { StatusLine("실종경보 오류", it, error = true) }
                if (!status.geocoderAvailable) StatusLine("주소 변환", "이 폰에서는 쓸 수 없어요", error = true)
                if (status.fields.isNotEmpty()) {
                    Text("받은 항목: ${status.fields.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MwColors.Subtle)
                }
                TextButton(onClick = onRefetch) { Text("지금 다시 받기") }
            }
        }
    }
}

@Composable
private fun LinkRow(label: String, onClick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyMedium,
        color = MwColors.Ink,
        modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
    )
}

/** 브라우저가 없는 폰에서도 앱이 죽지 않게 한다. */
private fun openLink(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
private fun appVersion(): String {
    val context = LocalContext.current
    return runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "-"
}

@Composable
private fun StatusLine(label: String, value: String, error: Boolean = false) {
    Row {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MwColors.Subtle, modifier = Modifier.width(84.dp))
        Text(value, style = MaterialTheme.typography.labelSmall, color = if (error) MwColors.Destructive else MwColors.Ink2)
    }
}

private val stampFormat = java.time.format.DateTimeFormatter.ofPattern("M/d HH:mm:ss")

private fun stamp(epochMs: Long): String =
    java.time.Instant.ofEpochMilli(epochMs).atZone(java.time.ZoneId.systemDefault()).format(stampFormat)

@Composable
private fun RestoreOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MwColors.Ink)
    }
}

private enum class PickMode(val label: String) { DONG("동 이름"), ADDRESS("도로명 주소") }

@Composable
private fun DongPicker(
    slot: PlaceSlot,
    search: DongSearch?,
    address: AddressSearchState,
    addressAvailable: Boolean,
    onQuery: (String) -> Unit,
    onAddressSearch: (String) -> Unit,
    onPick: (Dong) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by rememberSaveable { mutableStateOf(PickMode.DONG) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("닫기") } },
        title = { Text("${slot.label} 동네 정하기", style = MaterialTheme.typography.titleMedium) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChips(options = PickMode.entries, selected = mode, label = { it.label }, onSelect = { mode = it })
                when (mode) {
                    PickMode.DONG -> DongNameSearch(search, onQuery, onPick)
                    PickMode.ADDRESS -> AddressSearch(address, addressAvailable, onAddressSearch, onPick)
                }
            }
        },
    )
}

@Composable
private fun DongNameSearch(search: DongSearch?, onQuery: (String) -> Unit, onPick: (Dong) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(query) { onQuery(query) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            placeholder = { Text("동 이름 (예: 성산동, 마포 성산)") },
            modifier = Modifier.fillMaxWidth(),
        )
        val results = if (query.isBlank()) emptyList() else search?.results.orEmpty()
        when {
            query.isBlank() -> Hint("동·읍·면 이름을 입력해 주세요. 시나 구 이름을 함께 쓰면 더 빨리 찾아요.")
            search != null && search.query == query && results.isEmpty() -> Hint("찾는 동네가 없어요. 도로명 주소로도 찾아보세요.")
        }
        LazyColumn(Modifier.heightIn(max = 280.dp)) {
            items(results, key = { it.sigunguCode + it.fullName }) { dong ->
                PickRow(title = dong.name, subtitle = dong.sigungu, onClick = { onPick(dong) })
            }
        }
        Text(
            if (search?.isSample == true) {
                "검색은 기기 안에서만 해요. 지금은 개발용 예시 목록이에요."
            } else {
                "검색은 기기 안에서만 해요. 동네 목록: ${search?.source?.ifBlank { null } ?: "통계청 SGIS 행정동 경계"}"
            },
            style = MaterialTheme.typography.labelSmall,
            color = MwColors.Subtle,
        )
    }
}

@Composable
private fun AddressSearch(state: AddressSearchState, available: Boolean, onSearch: (String) -> Unit, onPick: (Dong) -> Unit) {
    if (!available) {
        Hint("도로명 검색은 카카오 주소 검색 키가 들어간 빌드에서만 쓸 수 있어요.")
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("예: 월드컵로 212") },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { onSearch(query) }, enabled = query.isNotBlank() && !state.loading) { Text("검색") }
        }
        when {
            state.loading -> Hint("찾는 중…")
            state.error != null -> Text(state.error, style = MaterialTheme.typography.bodySmall, color = MwColors.Destructive)
            state.query.isNotEmpty() && state.matches.isEmpty() -> Hint("찾는 주소가 없어요. 도로명과 건물번호를 함께 넣어 보세요.")
        }
        LazyColumn(Modifier.heightIn(max = 260.dp)) {
            items(state.matches, key = { it.hit.label + it.hit.lat + it.hit.lng }) { m ->
                val dong = m.dong
                PickRow(
                    title = m.hit.label,
                    subtitle = if (dong != null) "→ ${dong.name} (${dong.sigungu})로 저장" else "이 주소의 동네를 찾지 못했어요",
                    enabled = dong != null,
                    onClick = { dong?.let(onPick) },
                )
            }
        }
        Text(
            "입력한 주소는 카카오 주소 검색으로 보내져요. 정확한 주소는 저장하지 않고, 그 주소가 속한 동네만 저장해요.",
            style = MaterialTheme.typography.labelSmall,
            color = MwColors.Subtle,
        )
    }
}

@Composable
private fun PickRow(title: String, subtitle: String, onClick: () -> Unit, enabled: Boolean = true) {
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 9.dp),
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = if (enabled) MwColors.Ink else MwColors.Subtle)
        Text(subtitle, style = MaterialTheme.typography.labelSmall, color = if (enabled) MwColors.AccentOnSoft else MwColors.Subtle)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MwColors.Muted)
}

@Composable
private fun ConfirmDialog(title: String, body: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.titleMedium) },
        text = { Text(body, style = MaterialTheme.typography.bodySmall) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(action, color = MwColors.Destructive) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}
