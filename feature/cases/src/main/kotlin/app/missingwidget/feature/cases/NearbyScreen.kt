package app.missingwidget.feature.cases

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.missingwidget.core.ui.CaseRow
import app.missingwidget.core.ui.ChoiceChips
import app.missingwidget.core.ui.DemoBanner
import app.missingwidget.core.ui.MwColors
import app.missingwidget.core.ui.MwScreen
import app.missingwidget.core.ui.SourceFooter
import app.missingwidget.core.ui.SurfaceCard

/** 시안 "3. 근처 목록". */
@Composable
fun NearbyScreen(
    onOpenCase: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: NearbyViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { }
    }

    MwScreen(
        title = "근처 실종자",
        onBack = null,
        actions = { TextButton(onClick = onOpenSettings) { Text("설정", color = MwColors.Muted) } },
    ) {
        if (state.isDemo) {
            DemoBanner()
            Spacer(Modifier.height(10.dp))
        }
        state.selected?.let { Text(it.placeLine, style = MaterialTheme.typography.bodySmall, color = MwColors.Muted) }
        if (state.tabs.size > 1) {
            Spacer(Modifier.height(10.dp))
            ChoiceChips(
                options = state.tabs,
                selected = state.selected ?: state.tabs.first(),
                label = { it.label },
                onSelect = { viewModel.select(it.key) },
            )
        }
        if (state.needsBackgroundLocation) {
            Spacer(Modifier.height(10.dp))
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
        Spacer(Modifier.height(14.dp))

        when {
            state.loading -> Unit
            state.tabs.isEmpty() -> EmptyBox(
                title = "기준 위치가 없어요",
                body = "위치 권한을 켜거나 설정에서 동네를 저장해 주세요.",
                action = "설정으로" to onOpenSettings,
            )
            state.cards.isEmpty() -> EmptyBox(
                title = "근처 실종 신고 없음",
                body = "반경 ${state.radiusKm}km 안에 찾고 있는 사람이 없어요.",
                action = null,
            )
            else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.cards.forEach { card ->
                    CaseRow(card = card, photo = state.photos[card.id], now = state.now, onClick = { onOpenCase(card.id) })
                }
            }
        }

        if (state.showWidgetCard) {
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MwColors.AccentSoft)
                    .clickable(role = Role.Button, onClick = viewModel::requestPin)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("홈 화면에 위젯 추가", style = MaterialTheme.typography.titleSmall, color = MwColors.Ink)
                    Text("앱을 열지 않아도 근처 소식이 보여요", style = MaterialTheme.typography.bodySmall, color = MwColors.Muted)
                }
                Text("추가", style = MaterialTheme.typography.labelMedium, color = MwColors.AccentOnSoft)
            }
        }
        Spacer(Modifier.height(18.dp))
        SourceFooter("${checkedLabel(state.checkedAt)} 확인 · 자료 출처: 경찰청")
        Spacer(Modifier.height(18.dp))
    }
}

@Composable
private fun EmptyBox(title: String, body: String, action: Pair<String, () -> Unit>?) {
    SurfaceCard(Modifier.padding(top = 8.dp)) {
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = MwColors.Ink, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text(body, style = MaterialTheme.typography.bodySmall, color = MwColors.Muted, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        action?.let { (label, onClick) ->
            TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(label) }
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
            .background(MwColors.NowBg)
            .padding(start = 14.dp, top = 6.dp, bottom = 6.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MwColors.NowText, modifier = Modifier.weight(1f))
        TextButton(onClick = onAction) { Text(action, color = MwColors.NowText) }
    }
}
