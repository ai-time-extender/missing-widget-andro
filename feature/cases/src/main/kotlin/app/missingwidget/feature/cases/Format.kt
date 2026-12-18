package app.missingwidget.feature.cases

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val checkedFormat = DateTimeFormatter.ofPattern("M월 d일 HH:mm")

internal fun checkedLabel(epochMs: Long?): String =
    epochMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(checkedFormat) } ?: "아직 확인 전"

/**
 * "1시간 20분 전 처음 확인". 경찰청이 공개한 시각은 자료에 없어서, 이 자료가 처음 확인된 시각으로 센다.
 * (직접 받기·중계 모드는 이 기기가 처음 받은 시각, 서버 모드는 서버가 처음 받은 시각.)
 */
internal fun firstCheckedAgo(firstSeenAt: Long, now: Long): String {
    val minutes = ((now - firstSeenAt) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "방금 처음 확인"
        minutes < 60 -> "${minutes}분 전 처음 확인"
        minutes < 24 * 60 -> if (minutes % 60 == 0L) "${minutes / 60}시간 전 처음 확인" else "${minutes / 60}시간 ${minutes % 60}분 전 처음 확인"
        else -> "${minutes / (24 * 60)}일 전 처음 확인"
    }
}
