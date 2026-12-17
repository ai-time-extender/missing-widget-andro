package app.missingwidget.feature.cases

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.missingwidget.core.ui.CasePicture
import app.missingwidget.core.ui.DemoBanner
import app.missingwidget.core.ui.MwColors
import app.missingwidget.core.ui.MwScreen
import app.missingwidget.core.ui.PrimaryButton
import app.missingwidget.core.ui.SearchingNowTag
import app.missingwidget.core.ui.SourceFooter
import app.missingwidget.core.ui.dayOfSearch
import app.missingwidget.core.ui.formatFullDate
import app.missingwidget.core.ui.knownDress
import java.time.Instant
import java.time.ZoneId

/** 상세. 넘기기 화면과 같은 틀로 사진과 이름을 크게, 아래에 경찰청 자료를 줄마다 보여준다. 해제된 건이면 화면을 닫는다. */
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
    val today = Instant.ofEpochMilli(state.now).atZone(ZoneId.systemDefault()).toLocalDate()

    MwScreen(
        title = "실종자 정보",
        onBack = onBack,
        bottom = {
            PrimaryButton("봤어요 · 182에 알리기", onClick = { onSeen(card.id) }, modifier = Modifier.height(54.dp))
            Spacer(Modifier.height(10.dp))
            SourceFooter("자료 출처: 경찰청 · ${checkedLabel(state.checkedAt)} 기준")
        },
    ) {
        if (state.isDemo) {
            DemoBanner()
            Spacer(Modifier.height(10.dp))
        }
        Box(Modifier.fillMaxWidth().aspectRatio(4f / 5f)) {
            CasePicture(card = card, file = state.photo, modifier = Modifier.fillMaxSize(), cornerRadius = 20.dp)
            if (card.isSearchingNow(state.now)) {
                SearchingNowTag(Modifier.padding(12.dp), day = dayOfSearch(card.occurredOn, today))
            }
        }
        Spacer(Modifier.height(16.dp))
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
        )
        Spacer(Modifier.height(2.dp))
        Text(publishedAgo(card.firstSeenAt, state.now), style = MaterialTheme.typography.labelSmall, color = MwColors.Subtle)
        Spacer(Modifier.height(14.dp))

        val d = state.detail
        val dress = d?.dressFull?.takeIf { it.isNotBlank() && it != "옷차림 정보 없음" } ?: card.knownDress
        val body = listOfNotNull(card.heightCm?.let { "${it}cm" }, d?.weightKg?.let { "${it}kg" }).joinToString(" · ")
        Column {
            HorizontalDivider(color = MwColors.Line)
            d?.targetLabel?.let {
                Field("구분", it)
                HorizontalDivider(color = MwColors.Line)
            }
            Field("실종일", formatFullDate(card.occurredOn))
            HorizontalDivider(color = MwColors.Line)
            Field("장소", d?.addressFull ?: d?.areaFull ?: card.geo.areaLabel)
            HorizontalDivider(color = MwColors.Line)
            if (dress != null) Field("옷차림", dress) else Field("옷차림", "옷차림 정보 없음", MwColors.Subtle)
            if (body.isNotBlank()) {
                HorizontalDivider(color = MwColors.Line)
                Field("키 · 몸무게", body)
            }
            d?.bodyFeatures?.takeIf { it.isNotBlank() }?.let {
                HorizontalDivider(color = MwColors.Line)
                Field("특징", it)
            }
            HorizontalDivider(color = MwColors.Line)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun Field(label: String, value: String, valueColor: Color = MwColors.Ink) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MwColors.Subtle)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold), color = valueColor)
    }
}
