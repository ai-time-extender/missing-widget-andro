package app.missingwidget.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.missingwidget.core.model.CaseCard
import coil3.compose.AsyncImage
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

/** 사진을 아직 받지 못했을 때 그리는 사람 실루엣. 실제 인물처럼 보이지 않게 단순한 도형만 쓴다. */
@Composable
fun PersonSilhouette(modifier: Modifier = Modifier, background: Color = MwColors.PhotoBg, figure: Color = MwColors.PhotoFigure) {
    Canvas(modifier.background(background)) {
        val w = size.width
        val h = size.height
        val unit = minOf(w, h * 0.8f)
        drawCircle(figure, radius = unit * 0.21f, center = Offset(w / 2, h - unit * 0.78f))
        val path = Path().apply {
            moveTo(w / 2 - unit * 0.40f, h)
            cubicTo(w / 2 - unit * 0.40f, h - unit * 0.30f, w / 2 - unit * 0.22f, h - unit * 0.40f, w / 2, h - unit * 0.40f)
            cubicTo(w / 2 + unit * 0.22f, h - unit * 0.40f, w / 2 + unit * 0.40f, h - unit * 0.30f, w / 2 + unit * 0.40f, h)
            close()
        }
        drawPath(path, figure)
    }
}

/**
 * 경찰청 자료에 사진이 없는 사람. 성 한 글자를 크게 쓰고, 칸이 넉넉하면 이유를 적는다.
 * 실루엣과 달리 "아직 못 받음"이 아니라 "원래 없음"이라는 뜻이다.
 */
@Composable
fun NoPhotoBlock(initial: String, modifier: Modifier = Modifier, showLabel: Boolean = true) {
    BoxWithConstraints(
        modifier = modifier.background(MwColors.NoPhotoBg).semantics { contentDescription = "사진이 등록되지 않았어요" },
        contentAlignment = Alignment.Center,
    ) {
        val big = minOf(maxWidth, maxHeight)
        val glyph = with(LocalDensity.current) { (big * 0.42f).toSp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(initial, color = MwColors.NoPhotoText, fontFamily = PlexSansKr, fontWeight = FontWeight.Bold, fontSize = glyph, lineHeight = glyph)
            if (showLabel && big >= 140.dp) {
                Text(
                    "사진이 등록되지 않았어요",
                    style = MaterialTheme.typography.labelMedium,
                    color = MwColors.Subtle,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
    }
}

/**
 * 사람 사진 칸. 파일이 있으면 사진, 경찰청 자료에 사진이 없으면 성 한 글자,
 * 사진은 있지만 아직 받지 못했으면 실루엣을 그린다.
 */
@Composable
fun CasePicture(
    card: CaseCard,
    file: File?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    showNoPhotoLabel: Boolean = true,
) {
    val shaped = modifier.clip(RoundedCornerShape(cornerRadius))
    when {
        file != null && file.exists() -> AsyncImage(
            model = file,
            contentDescription = "${card.name} 사진",
            contentScale = ContentScale.Crop,
            modifier = shaped.background(MwColors.PhotoBg),
        )
        card.photoToken == null -> NoPhotoBlock(card.initial, shaped, showNoPhotoLabel)
        else -> PersonSilhouette(shaped)
    }
}

/** 카드 없이 파일만 있을 때(봤어요 화면 등). 파일이 없으면 실루엣. */
@Composable
fun CasePhoto(file: File?, modifier: Modifier = Modifier, contentDescription: String? = null, cornerRadius: Dp = 12.dp) {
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

/** "지금 찾는 중 · 2일째". 사진 위에 얹는 주황 띠. */
@Composable
fun SearchingNowTag(modifier: Modifier = Modifier, day: Int? = null) {
    Text(
        text = if (day != null && day >= 1) "지금 찾는 중 · ${day}일째" else "지금 찾는 중",
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, fontSize = 13.sp),
        color = MwColors.NowText,
        modifier = modifier
            .background(MwColors.NowBg, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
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

/** 페이지 위치 점. 지금 보는 점만 길고 진하다. 너무 많으면 점 대신 숫자만 쓴다. */
@Composable
fun PageDots(count: Int, current: Int, modifier: Modifier = Modifier) {
    if (count <= 1) return
    if (count > 12) {
        Text(
            "${current + 1} / $count",
            style = MaterialTheme.typography.labelSmall,
            color = MwColors.Subtle,
            textAlign = TextAlign.Center,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        repeat(count) { i ->
            val on = i == current
            Box(
                Modifier
                    .size(width = if (on) 18.dp else 6.dp, height = 6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(if (on) MwColors.Ink else MwColors.DotOff),
            )
        }
    }
}

private val monthDay = DateTimeFormatter.ofPattern("M월 d일")
private val fullDateFormat = DateTimeFormatter.ofPattern("yyyy년 M월 d일")

/** "2026-12-14" → "12월 14일" */
fun formatMissingDate(isoDate: String): String =
    runCatching { LocalDate.parse(isoDate).format(monthDay) }.getOrDefault(isoDate)

/** "2026-12-14" → "2026년 12월 14일" */
fun formatFullDate(isoDate: String): String =
    runCatching { LocalDate.parse(isoDate).format(fullDateFormat) }.getOrDefault(isoDate)

/** 실종일부터 오늘까지 며칠째인지. 실종 당일이 1일째. 날짜를 못 읽으면 null. */
fun dayOfSearch(isoDate: String, today: LocalDate): Int? =
    runCatching { ChronoUnit.DAYS.between(LocalDate.parse(isoDate), today).toInt() + 1 }.getOrNull()?.takeIf { it >= 1 }

private val unknownDress = setOf("", "옷차림 정보 없음", "불상", "미상", "기타", "-", "null")

/** 경찰청 자료에 옷차림이 실제로 있을 때만 그 글. 없으면 null. */
val CaseCard.knownDress: String?
    get() = dressSummary.trim().takeUnless { it in unknownDress }

/** 사진이 없을 때 크게 쓰는 성 한 글자. "홍길동" → "홍" */
val CaseCard.initial: String
    get() = name.trim().let { if (it.isEmpty() || it == "이름 미상") "?" else it.substring(0, it.offsetByCodePoints(0, 1)) }

/** 미리보기와 사진 영역 비율을 맞추기 위한 기본 크기. */
val PhotoAspect = Size(3f, 4f)
