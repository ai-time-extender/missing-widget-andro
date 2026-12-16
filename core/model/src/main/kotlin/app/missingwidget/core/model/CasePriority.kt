package app.missingwidget.core.model

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 표시 우선순위 (설계서 "표시 우선순위"):
 * 1. "지금 찾는 중" 건, 가까운 순
 * 2. 발생 7일 이내 건, 가까운 순
 * 3. 나머지, 가까운 순
 */
object CasePriority {
    const val RECENT_DAYS = 7L

    fun sort(cases: List<CaseCard>, origins: List<Origin>, now: Long, today: LocalDate): List<CaseCard> =
        cases.sortedWith(
            compareBy<CaseCard> { tier(it, now, today) }
                .thenBy { nearestDistance(it, origins) }
                .thenByDescending { it.firstSeenAt }
                .thenBy { it.id },
        )

    internal fun tier(card: CaseCard, now: Long, today: LocalDate): Int = when {
        card.isSearchingNow(now) -> 0
        isRecent(card, today) -> 1
        else -> 2
    }

    private fun isRecent(card: CaseCard, today: LocalDate): Boolean {
        val occurred = runCatching { LocalDate.parse(card.occurredOn) }.getOrNull() ?: return false
        val days = ChronoUnit.DAYS.between(occurred, today)
        return days in 0..RECENT_DAYS
    }

    private fun nearestDistance(card: CaseCard, origins: List<Origin>): Double =
        origins.minOfOrNull { Proximity.effectiveDistanceMeters(it.point, card.geo) } ?: 0.0
}
