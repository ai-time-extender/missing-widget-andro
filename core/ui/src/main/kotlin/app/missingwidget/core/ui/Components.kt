package app.missingwidget.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.missingwidget.core.model.CaseCard
import coil3.compose.AsyncImage
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** 사진이 없거나 아직 받지 못했을 때 그리는 사람 실루엣. 실제 인물처럼 보이지 않게 단순한 도형만 쓴다. */
@Composable
fun PersonSilhouette(modifier: Modifier = Modifier, background: Color = MwColors.PhotoBg, figure: Color = MwColors.PhotoFigure) {
    Canvas(modifier.background(background)) {
        val w = size.width
        val h = size.height
        drawCircle(figure, radius = w * 0.21f, center = Offset(w / 2, h * 0.40f))
        val path = Path().apply {
            moveTo(w * 0.10f, h)
            cubicTo(w * 0.10f, h * 0.76f, w * 0.28f, h * 0.68f, w / 2, h * 0.68f)
            cubicTo(w * 0.72f, h * 0.68f, w * 0.90f, h * 0.76f, w * 0.90f, h)
            close()
        }
        drawPath(path, figure)
    }
}

@Composable
fun CasePhoto(file: File?, modifier: Modifier = Modifier, contentDescription: String? = null, cornerRadius: Dp = 10.dp) {
    val shaped = modifier.clip(RoundedCornerShape(cornerRadius))
    if (file != null && file.exists()) {
        AsyncImage(
            model = file,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = shaped.background(MwColors.PhotoBg),
        )
    } else {
        PersonSilhouette(shaped)
    }
}

@Composable
fun SearchingNowTag(modifier: Modifier = Modifier) {
    Text(
        text = "지금 찾는 중",
        style = MaterialTheme.typography.labelSmall,
        color = MwColors.NowText,
        modifier = modifier
            .background(MwColors.NowBg, RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

/** 근처 목록의 카드 한 줄. 시안 "3. 근처 목록". */
@Composable
fun CaseRow(card: CaseCard, photo: File?, now: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MwColors.Surface)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CasePhoto(photo, Modifier.size(width = 76.dp, height = 96.dp))
        Column(
            modifier = Modifier.weight(1f).heightIn(min = 96.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (card.isSearchingNow(now)) SearchingNowTag()
            Text(card.headline, style = MaterialTheme.typography.titleMedium, color = MwColors.Ink)
            Text(card.dressSummary, style = MaterialTheme.typography.bodySmall, color = MwColors.Ink2, maxLines = 2)
            Box(Modifier.weight(1f, fill = true), contentAlignment = Alignment.BottomStart) {
                Text(
                    "${card.geo.areaLabel} · ${formatMissingDate(card.occurredOn)} 실종",
                    style = MaterialTheme.typography.labelSmall,
                    color = MwColors.Subtle,
                )
            }
        }
    }
}

@Composable
fun SourceFooter(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MwColors.Subtle,
        textAlign = TextAlign.Center,
        modifier = modifier.fillMaxWidth(),
    )
}

/** 개발용 예시 데이터로 돌고 있을 때 화면 위에 띄우는 띠. */
@Composable
fun DemoBanner(modifier: Modifier = Modifier) {
    Text(
        text = "예시 데이터입니다. 실제 실종자가 아닙니다.",
        style = MaterialTheme.typography.labelSmall,
        color = MwColors.AccentOnSoft,
        textAlign = TextAlign.Center,
        modifier = modifier
            .fillMaxWidth()
            .background(MwColors.AccentSoft, RoundedCornerShape(10.dp))
            .padding(vertical = 6.dp),
    )
}

private val monthDay = DateTimeFormatter.ofPattern("M월 d일")

/** "2026-12-14" → "12월 14일" */
fun formatMissingDate(isoDate: String): String =
    runCatching { LocalDate.parse(isoDate).format(monthDay) }.getOrDefault(isoDate)

/** 미리보기와 사진 영역 비율을 맞추기 위한 기본 크기. */
val PhotoAspect = Size(3f, 4f)
