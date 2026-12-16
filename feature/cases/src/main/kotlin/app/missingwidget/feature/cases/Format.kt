package app.missingwidget.feature.cases

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val checkedFormat = DateTimeFormatter.ofPattern("M월 d일 HH:mm")

internal fun checkedLabel(epochMs: Long?): String =
    epochMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(checkedFormat) } ?: "아직 확인 전"

/** "1시간 20분 전 공개" */
internal fun publishedAgo(firstSeenAt: Long, now: Long): String {
    val minutes = ((now - firstSeenAt) / 60_000).coerceAtLeast(0)
    return when {
        minutes < 1 -> "방금 공개"
        minutes < 60 -> "${minutes}분 전 공개"
        minutes < 24 * 60 -> if (minutes % 60 == 0L) "${minutes / 60}시간 전 공개" else "${minutes / 60}시간 ${minutes % 60}분 전 공개"
        else -> "${minutes / (24 * 60)}일 전 공개"
    }
}
