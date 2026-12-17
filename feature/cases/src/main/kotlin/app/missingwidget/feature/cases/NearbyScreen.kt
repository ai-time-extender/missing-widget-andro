package app.missingwidget.feature.cases

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.PhotoFrame
import app.missingwidget.core.model.WidgetDisplay
import app.missingwidget.core.ui.CasePicture
import app.missingwidget.core.ui.ChoiceChips
import app.missingwidget.core.ui.DemoBanner
import app.missingwidget.core.ui.MwColors
import app.missingwidget.core.ui.MwScreen
import app.missingwidget.core.ui.PageDots
import app.missingwidget.core.ui.PrimaryButton
import app.missingwidget.core.ui.SearchingNowTag
import app.missingwidget.core.ui.SecondaryButton
import app.missingwidget.core.ui.SourceFooter
import app.missingwidget.core.ui.SurfaceCard
import app.missingwidget.core.ui.dayOfSearch
import app.missingwidget.core.ui.formatFullDate
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 디자인 시안 E "한 사람씩 넘기기". 한 화면에 한 사람만 크게 보여주고 옆으로 넘겨 다음 사람을 본다.
 * 거리와 지도는 보여주지 않는다. 위치는 "망원동 부근"과 실종 날짜뿐이다.
 */
@Composable
fun NearbyScreen(
    onOpenCase: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onSeen: (String) -> Unit,
    viewModel: NearbyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }
    val cards = state.cards
    val pager = rememberPagerState(pageCount = { cards.size })
    val current = cards.getOrNull(pager.currentPage.coerceAtMost(cards.lastIndex))

    MwScreen(
        title = "찾고 있어요",
        onBack = null,
        scrollable = false,
        horizontalPadding = 0.dp,
        actions = {
            if (cards.size > 1) {
                Text(
                    "${pager.currentPage + 1} / ${cards.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MwColors.Subtle,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
            TextButton(onClick = onOpenSettings) { Text("설정", style = MaterialTheme.typography.labelMedium, color = MwColors.Muted) }
        },
        bottom = {
            if (current != null) {
                CaseActions(
                    count = cards.size,
                    page = pager.currentPage,
                    onSeen = { onSeen(current.id) },
                    onOpen = { onOpenCase(current.id) },
                    footer = "${checkedLabel(state.checkedAt)} 확인 · 자료 출처: 경찰청",
                )
            }
        },
    ) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (state.isDemo) {
                DemoBanner()
                Spacer(Modifier.height(10.dp))
            }
            if (state.tabs.size > 1) {
                ChoiceChips(
                    options = state.tabs,
                    selected = state.selected ?: state.tabs.first(),
                    label = { it.label },
                    onSelect = { viewModel.select(it.key) },
                )
                Spacer(Modifier.height(8.dp))
            }
            state.selected?.let { Text(it.placeLine, style = MaterialTheme.typography.bodySmall, color = MwColors.Subtle) }
            if (state.needsBackgroundLocation) {
                Spacer(Modifier.height(8.dp))
                Notice(
                    text = "위치 권한이 '앱 사용 중에만'이에요. 위젯이 움직인 동네를 늦게 따라가요.",
                    action = "설정 열기",
                    onAction = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                )
            }
            // 카드가 있어도 자료가 오래됐거나 일부만 확인됐으면 한 줄로 알린다.
            statusNotice(state)?.let { text ->
                Spacer(Modifier.height(8.dp))
                Notice(text = text, action = "다시 확인", onAction = viewModel::refresh)
            }
            if (state.showWidgetCard) {
                Spacer(Modifier.height(8.dp))
                WidgetHint(onAdd = viewModel::requestPin)
            }
            Spacer(Modifier.height(12.dp))
        }

        when {
            state.loading -> Unit
            state.tabs.isEmpty() -> EmptyBox(
                title = "기준 위치가 없어요",
                body = "위치 권한을 켜거나 설정에서 동네를 저장해 주세요.",
                action = "설정으로" to onOpenSettings,
            )
            // "없어요"는 끝까지 정상으로 확인했을 때만. 받기 실패·확인 중·일부만 확인은 따로 말한다.
            cards.isEmpty() -> when (val d = state.display) {
                is WidgetDisplay.Checking -> EmptyBox(
                    title = "근처 신고를 확인하고 있어요",
                    body = "지금 동네와 반경으로 경찰청 자료를 받고 있어요.\n인터넷에 연결되어 있으면 곧 보여 드려요.",
                    action = null,
                )
                is WidgetDisplay.Unavailable, WidgetDisplay.PhotosHidden -> EmptyBox(
                    title = "현재 최신 실종 신고 정보를 확인할 수 없어요",
                    body = "근처에 신고가 없다는 뜻이 아니에요. 인터넷 연결을 확인해 주세요.\n마지막 확인: ${checkedLabel(state.checkedAt)}",
                    action = "다시 확인" to viewModel::refresh,
                )
                is WidgetDisplay.Empty -> if (d.partial) {
                    EmptyBox(
                        title = "일부 신고만 확인했어요",
                        body = "확인된 신고 중엔 반경 ${state.radiusKm}km 안에 없어요. 위치를 찾지 못했거나 받지 못한 신고가 있을 수 있어요.\n${checkedLabel(state.checkedAt)} 확인 · 자료 출처: 경찰청",
                        action = "다시 확인" to viewModel::refresh,
                    )
                } else {
                    NoneNearby(state)
                }
                else -> NoneNearby(state)
            }
            else -> CasePager(
                pager = pager,
                cards = cards,
                photos = state.photos,
                now = state.now,
                onOpenCase = onOpenCase,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun CasePager(
    pager: PagerState,
    cards: List<CaseCard>,
    photos: Map<String, File?>,
    now: Long,
    onOpenCase: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
    HorizontalPager(
        state = pager,
        // 오른쪽을 더 비워 다음 사람의 사진 끝이 보이게 한다.
        contentPadding = PaddingValues(start = 20.dp, end = 36.dp),
        pageSpacing = 12.dp,
        key = { cards[it].id },
        verticalAlignment = Alignment.Top,
        modifier = modifier.fillMaxWidth(),
    ) { page ->
        val card = cards[page]
        CasePage(card = card, photo = photos[card.id], now = now, today = today, onOpen = { onOpenCase(card.id) })
    }
}

/** 한 사람: 큰 사진, 큰 이름, 동네와 날짜, 옷차림. 누르면 상세. */
@Composable
private fun CasePage(card: CaseCard, photo: File?, now: Long, today: LocalDate, onOpen: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClickLabel = "자세히 보기", onClick = onOpen),
    ) {
        // 사진 칸은 세로 3:4까지만 키우고, 화면이 낮으면 남는 높이에 맞춰 줄인다.
        // 사진은 자르지 않고 칸 안에 통째로 넣는다.
        CasePicture(
            card = card,
            file = photo,
            modifier = Modifier.weight(1f, fill = false).aspectRatio(PhotoFrame.ASPECT),
            cornerRadius = 20.dp,
        )
        Spacer(Modifier.height(14.dp))
        // "지금 찾는 중"은 사진을 가리지 않게 사진 아래, 이름 위에 둔다.
        if (card.isSearchingNow(now)) {
            SearchingNowTag(day = dayOfSearch(card.occurredOn, today))
            Spacer(Modifier.height(8.dp))
        }
        Text(
            buildAnnotatedString {
                append(card.name)
                append(" ")
                withStyle(SpanStyle(fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = MwColors.Subtle, letterSpacing = 0.sp)) {
                    append(listOfNotNull(card.ageLabel, card.sex.label.ifBlank { null }).joinToString(" · "))
                }
            },
            style = MaterialTheme.typography.displaySmall,
            color = MwColors.Ink,
            maxLines = 2,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            listOfNotNull(card.geo.areaLabel, formatFullDate(card.occurredOn), card.heightCm?.let { "${it}cm" }).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MwColors.Subtle,
            maxLines = 2,
        )
        // 경찰청 자료에 옷차림이 없거나 "불상"이면 줄째 숨긴다.
        card.knownDress?.let { dress ->
            Spacer(Modifier.height(10.dp))
            Text(dress, style = MaterialTheme.typography.titleLarge, color = MwColors.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 아래 고정 줄: 위치 점, "봤어요 · 182", "자세히", 출처. 지금 보고 있는 사람에 대해 동작한다. */
@Composable
private fun CaseActions(count: Int, page: Int, onSeen: () -> Unit, onOpen: () -> Unit, footer: String) {
    Column {
        PageDots(count = count, current = page)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton("봤어요 · 182", onClick = onSeen, modifier = Modifier.weight(1f).height(54.dp))
            Spacer(Modifier.width(8.dp))
            SecondaryButton("자세히", onClick = onOpen, modifier = Modifier.width(96.dp).height(54.dp))
        }
        Spacer(Modifier.height(10.dp))
        SourceFooter(footer)
    }
}

@Composable
private fun NoneNearby(state: NearbyUiState) {
    EmptyBox(
        title = "근처에서 찾고 있는 사람이 없어요",
        body = "반경 ${state.radiusKm}km 안의 실종 신고가 없어요.\n${checkedLabel(state.checkedAt)} 확인 · 자료 출처: 경찰청",
        action = null,
    )
}

/** 카드가 보일 때 위에 띄우는 한 줄. 정상이면 null. */
private fun statusNotice(state: NearbyUiState): String? {
    if (state.cards.isEmpty()) return null
    if (state.photosHidden) return "하루 넘게 새 자료를 받지 못해 사진을 가렸어요. 이미 찾은 사람이 있을 수 있어요."
    val d = state.display as? WidgetDisplay.Cards ?: return null
    return when {
        d.stale -> "최신 자료를 받지 못했어요. ${checkedLabel(state.checkedAt)} 기준 목록이에요."
        d.partial -> "일부 신고만 확인했어요. 위치를 찾지 못한 신고는 빠졌을 수 있어요."
        else -> null
    }
}

@Composable
private fun WidgetHint(onAdd: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MwColors.AccentSoft)
            .clickable(role = Role.Button, onClick = onAdd)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("홈 화면에 위젯을 두면 앱을 열지 않아도 보여요", style = MaterialTheme.typography.bodySmall, color = MwColors.Ink, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        Text("추가", style = MaterialTheme.typography.labelMedium, color = MwColors.Ink)
    }
}

@Composable
private fun EmptyBox(title: String, body: String, action: Pair<String, () -> Unit>?) {
    SurfaceCard(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MwColors.Ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text(body, style = MaterialTheme.typography.bodySmall, color = MwColors.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        action?.let { (label, onClick) ->
            TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label, color = MwColors.Ink) }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Notice(text: String, action: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MwColors.WarnBg)
            .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MwColors.WarnText, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action, color = MwColors.WarnText) }
    }
}
