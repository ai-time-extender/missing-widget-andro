package app.missingwidget.feature.cases

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.missingwidget.core.ui.CasePhoto
import app.missingwidget.core.ui.DemoBanner
import app.missingwidget.core.ui.MwColors
import app.missingwidget.core.ui.MwScreen
import app.missingwidget.core.ui.PrimaryButton
import app.missingwidget.core.ui.SearchingNowTag
import app.missingwidget.core.ui.SourceFooter
import app.missingwidget.core.ui.SurfaceCard
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** 시안 "4. 상세". 해제되어 기기에서 지워진 건이면 화면을 닫는다. */
@Composable
fun DetailScreen(
    onBack: () -> Unit,
    onSeen: (String) -> Unit,
    viewModel: CaseViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val card = state.card
    LaunchedEffect(state.loading, card) { if (!state.loading && card == null) onBack() }
    if (card == null) return

    MwScreen(
        title = "실종자 정보",
        onBack = onBack,
        bottom = {
            PrimaryButton("봤어요 · 182에 알리기", onClick = { onSeen(card.id) })
            Spacer(Modifier.height(10.dp))
            SourceFooter("자료 출처: 경찰청 · ${checkedLabel(state.checkedAt)} 기준")
        },
    ) {
        if (state.isDemo) {
            DemoBanner()
            Spacer(Modifier.height(10.dp))
        }
        CasePhoto(
            file = state.photo,
            contentDescription = "${card.maskedName} 사진",
            cornerRadius = 18.dp,
            modifier = Modifier.fillMaxWidth(0.62f).aspectRatio(3f / 4f).align(Alignment.CenterHorizontally),
        )
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (card.isSearchingNow(state.now)) {
                SearchingNowTag()
                Spacer(Modifier.width(8.dp))
            }
            Text(publishedAgo(card.firstSeenAt, state.now), style = MaterialTheme.typography.labelSmall, color = MwColors.Subtle)
        }
        Spacer(Modifier.height(6.dp))
        Text(card.headline, style = MaterialTheme.typography.titleLarge, color = MwColors.Ink)
        Spacer(Modifier.height(14.dp))
        SurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field("실종일", fullDate(card.occurredOn))
                HorizontalDivider(color = MwColors.Line)
                Field("장소", state.detail?.areaFull ?: card.geo.areaLabel)
                HorizontalDivider(color = MwColors.Line)
                Field("옷차림", state.detail?.dressFull ?: card.dressSummary)
                val features = listOfNotNull(card.heightCm?.let { "키 ${it}cm" }, state.detail?.bodyFeatures).joinToString(", ")
                if (features.isNotBlank()) {
                    HorizontalDivider(color = MwColors.Line)
                    Field("특징", features)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Field(label: String, value: String) {
    Row {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MwColors.Subtle, modifier = Modifier.width(64.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MwColors.Ink, modifier = Modifier.padding(start = 4.dp))
    }
}

private val fullDateFormat = DateTimeFormatter.ofPattern("yyyy년 M월 d일")

private fun fullDate(iso: String) = runCatching { LocalDate.parse(iso).format(fullDateFormat) }.getOrDefault(iso)
