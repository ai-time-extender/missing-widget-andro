package app.missingwidget.core.data.direct

/**
 * 여러 쪽으로 나눠 오는 안전Dream 목록을 모으고, 끝까지 받았는지 판단한다.
 * 외부 검토(0.2.0) R01~R10: 목록 없는 응답, 첫 쪽이 짧은 응답, 쪽 상한, 같은 쪽 반복을
 * "정상 0건"이나 "다 받음"으로 처리하지 않는다.
 *
 * - 총건수가 있으면 총건수만큼 고유 행을 모을 때까지 받는다(쪽이 pageSize보다 짧아도 이어 받는다).
 * - 총건수가 없으면 pageSize보다 짧은 쪽이 오면 끝으로 본다.
 * - 새 행이 하나도 없는 쪽(같은 쪽 반복, 빈 쪽)이 오면 멈추고, 모자라면 "일부만"으로 남긴다.
 * - 총건수가 1 이상인데 한 행도 못 받으면 실패다.
 */
class Safe182Collector(private val pageSize: Int, private val maxPages: Int) {
    private val rows = LinkedHashSet<String>()
    private val byId = LinkedHashMap<String, Safe182Record>()
    private val inline = LinkedHashMap<String, String>()
    private var fields: List<String> = emptyList()
    private var total: Int? = null
    private var pages = 0
    private var lastPageRows = 0
    private var stalled = false

    /** 한 쪽을 더한다. 다음 쪽을 받아야 하면 true. */
    fun add(page: Safe182Page): Boolean {
        pages++
        if (fields.isEmpty()) fields = page.fieldNames
        page.totalCount?.let { total = it }
        val before = rows.size
        rows += page.rowKeys.ifEmpty { page.records.map { it.id } }
        page.records.forEach { byId.putIfAbsent(it.id, it) }
        page.inlinePhotos.forEach { (id, b64) -> inline.putIfAbsent(id, b64) }
        lastPageRows = page.rawCount
        val added = rows.size - before
        if (added == 0) {
            stalled = page.rawCount > 0
            return false
        }
        if (pages >= maxPages) return false
        val t = total
        return if (t != null) rows.size < t else page.rawCount >= pageSize
    }

    /** 모은 결과. 총건수가 있는데 하나도 못 받았으면 실패로 던진다. */
    fun finish(): Collected {
        val t = total
        if (t != null && t > 0 && rows.isEmpty()) {
            throw Safe182Exception("EMPTY", "총 ${t}건이라는데 목록을 받지 못했어요")
        }
        val incomplete = when {
            t != null && rows.size < t && stalled -> "같은 쪽이 되풀이돼 ${t}건 중 ${rows.size}건만 받았어요"
            t != null && rows.size < t -> "${t}건 중 ${rows.size}건만 받았어요"
            t == null && pages >= maxPages && lastPageRows >= pageSize -> "목록을 끝까지 받지 못했어요(${rows.size}건까지)"
            else -> null
        }
        return Collected(
            records = byId.values.toList(),
            rawRows = rows.size,
            fields = fields,
            inline = inline,
            incomplete = incomplete,
        )
    }

    data class Collected(
        val records: List<Safe182Record>,
        /** 고유 행 수(읽지 못해 건너뛴 행 포함). */
        val rawRows: Int,
        val fields: List<String>,
        val inline: Map<String, String>,
        /** 끝까지 받지 못했으면 그 이유. 다 받았으면 null. */
        val incomplete: String?,
    )
}
