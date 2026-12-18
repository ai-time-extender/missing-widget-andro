package app.missingwidget.core.data.direct

import app.missingwidget.core.model.Sex
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest
import java.time.LocalDate

/**
 * 안전Dream 한 건을 앱에서 쓸 모양으로 바꾼 것. 이름은 경찰청 자료의 성명을 그대로 쓴다.
 * 경찰청이 주는 항목은 모두 담는다. 대상 구분은 상세 화면에만 쓴다.
 */
@Serializable
data class Safe182Record(
    val id: String,
    /** 기기에 저장한 예전 파일(records.json)도 읽히도록 저장 이름은 그대로 둔다. */
    @SerialName("maskedName") val name: String,
    val ageAtMissing: Int,
    val ageNow: Int? = null,
    val sex: Sex = Sex.UNKNOWN,
    /** ISO 날짜 (2026-12-14) */
    val occurredOn: String,
    /** 경찰청이 준 발생 장소에서 동(읍·면) 단위까지만 남긴 것. 예: "서울 마포구 망원동" */
    val area: String,
    /** 카드에 보이는 동네. 예: "망원동 부근" */
    val areaLabel: String,
    /** 동 단위까지 알 수 있는지. 아니면 좌표의 불확실 반경을 넓힌다. */
    val dongLevel: Boolean,
    val dressFull: String,
    val heightCm: Int? = null,
    val weightKg: Int? = null,
    val bodyFeatures: String? = null,
    /** 발생장소 전체(번지 포함, 시도 이름만 줄임). 예: "서울 마포구 망원동 123-4 앞" */
    val address: String? = null,
    /** 대상구분. 예: "아동(18세 미만)", "치매 환자" */
    val target: String? = null,
    /** 사진 주소. 응답에 사진 항목이 있을 때만. */
    val photoUrl: String? = null,
    /** 실종경보 목록에서 온 건. "지금 찾는 중" 판단에 쓴다. */
    val fromAlert: Boolean = false,
)

data class Safe182Page(
    val totalCount: Int?,
    val records: List<Safe182Record>,
    /** 원본 목록에 있던 건수(건너뛴 것 포함). */
    val rawCount: Int,
    /** 첫 건의 항목 이름들. 값은 담지 않는다(문제 찾기용). */
    val fieldNames: List<String>,
    /** 사진이 응답 안에 base64로 들어 있는 경우: 건 ID → base64 */
    val inlinePhotos: Map<String, String>,
    /** 원본 목록 각 행의 고유 값(신고 번호, 없으면 행 내용의 해시). 건너뛴 행도 담아 중복·누락을 센다. */
    val rowKeys: List<String> = emptyList(),
)

class Safe182Exception(val code: String, message: String) : Exception(message)

/**
 * 안전Dream Open API 응답 해석. 공개 문서의 항목 이름을 따르되, 문서와 실제가 다를 수 있어
 * 값이 없거나 형식이 달라도 건을 최대한 살리고, 못 쓰는 건은 건너뛴다.
 */
object Safe182Parser {
    const val UNKNOWN_NAME = "이름 미상"
    private val json = Json { ignoreUnknownKeys = true }
    private const val PHOTO_BASE = "https://www.safe182.go.kr/api/lcm/imgView.do?msspsnIdntfccd="
    /** 동·읍·면·리·가. 한글로 시작해야 한다("101동" 같은 건물 동은 아니다). */
    private val dongToken = Regex("^[가-힣][가-힣0-9·.]*(동|읍|면|리|가)$")
    private val riToken = Regex("^[가-힣][가-힣0-9·.]*리$")
    private val sigunguToken = Regex("^[가-힣]+(시|군|구)$")
    /** 리로 끝나지만 동네 이름이 아닌 말. */
    private val notPlaces = setOf("사거리", "삼거리", "오거리", "육거리", "네거리", "교차로", "거리")
    private val sidoShort = setOf("서울", "부산", "대구", "인천", "광주", "대전", "울산", "세종", "경기", "강원", "충북", "충남", "전북", "전남", "경북", "경남", "제주")

    fun parse(body: String, fromAlert: Boolean): Safe182Page {
        val text = body.trim()
        if (text.startsWith("<")) throw Safe182Exception("XML", "JSON이 아닌 응답(XML/HTML)을 받았어요")
        val root = runCatching { json.parseToJsonElement(text).jsonObject }
            .getOrElse { throw Safe182Exception("PARSE", "응답을 해석하지 못했어요") }
        val result = root.str("result")
        if (result != null && result != "00") {
            throw Safe182Exception(result, "안전Dream 응답 $result: ${root.str("msg") ?: "오류"}")
        }
        val totalCount = root.str("totalCount")?.filter { it.isDigit() }?.toIntOrNull()
        val array = root["list"] as? JsonArray
        if (array == null) {
            // 목록이 없는 응답은 "0건"이 확실할 때만 받아들인다(빈 객체, 총건수만 있는 응답은 실패).
            if (totalCount == 0) return Safe182Page(0, emptyList(), 0, emptyList(), emptyMap())
            throw Safe182Exception("NOLIST", "응답에 목록이 없어요")
        }
        val list = array.mapNotNull { it as? JsonObject }
        if (list.size < array.size) throw Safe182Exception("LIST", "목록 형식이 달라요")
        val inline = mutableMapOf<String, String>()
        val records = list.mapNotNull { item -> toRecord(item, fromAlert)?.also { r -> inlinePhoto(item)?.let { inline[r.id] = it } } }
        return Safe182Page(
            totalCount = totalCount,
            records = records,
            rawCount = list.size,
            fieldNames = list.firstOrNull()?.keys?.sorted().orEmpty(),
            inlinePhotos = inline,
            rowKeys = list.map { item -> item.str("msspsnIdntfccd", "msspsnIdntfcCd") ?: ("row-" + stableId(item.toString())) },
        )
    }

    internal fun toRecord(item: JsonObject, fromAlert: Boolean): Safe182Record? {
        val occurredOn = isoDate(item.str("occrde")) ?: return null
        val age = item.int("age")
        val ageNow = item.int("ageNow")
        val ageAtMissing = age ?: ageNow ?: return null
        val name = item.str("nm") ?: ""
        val address = item.str("occrAdres") ?: return null
        val place = place(address) ?: return null
        val code = item.str("msspsnIdntfccd", "msspsnIdntfcCd")
        val id = "s182-" + (code ?: stableId(name, occurredOn, ageAtMissing, address, item.str("sexdstnDscd")))
        val photoUrl = photoUrl(item) ?: code?.let { PHOTO_BASE + it }
        return Safe182Record(
            id = id,
            name = name.trim().ifEmpty { UNKNOWN_NAME },
            ageAtMissing = ageAtMissing,
            ageNow = ageNow?.takeIf { it != ageAtMissing },
            sex = sex(item.str("sexdstnDscd")),
            occurredOn = occurredOn,
            area = place.first,
            areaLabel = place.second,
            dongLevel = place.third,
            dressFull = item.str("alldressingDscd")?.known()?.squash() ?: "옷차림 정보 없음",
            heightCm = item.int("height")?.takeIf { it in 40..230 },
            weightKg = item.int("bdwgh")?.takeIf { it in 2..250 },
            address = fullAddress(address),
            target = target(item.str("writngTrgetDscd")),
            bodyFeatures = listOf("frmDscd", "faceshpeDscd", "hairshpeDscd", "haircolrDscd", "etcSpfeatr")
                .mapNotNull { item.str(it)?.known()?.squash() }
                .distinct()
                .joinToString(", ")
                .ifBlank { null },
            photoUrl = photoUrl,
            fromAlert = fromAlert,
        )
    }

    /** "서울특별시 마포구 망원동 123-4 앞" → "서울 마포구 망원동 123-4 앞". 시도 이름만 줄이고 나머지는 그대로. */
    fun fullAddress(address: String): String? =
        address.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.map(::shortRegion).joinToString(" ").ifBlank { null }

    /** 경찰청 대상구분 코드(또는 글)를 읽기 쉬운 말로. 불상이면 null. */
    fun target(value: String?): String? = when (val v = value?.trim().orEmpty()) {
        "" , "080", "불상", "불상(기타)", "null" -> null
        "010" -> "아동(18세 미만)"
        "020" -> "가출인"
        "040" -> "시설보호 무연고자"
        "060" -> "지적장애인"
        "061" -> "지적장애인(18세 미만)"
        "062" -> "지적장애인(18세 이상)"
        "070" -> "치매 환자"
        else -> if (v.all { it.isDigit() }) null else v.replace("정상아동", "아동").replace("치매질환자", "치매 환자")
    }

    /**
     * "서울특별시 마포구 망원동 123-4 앞" → ("서울 마포구 망원동", "망원동 부근", true). 번지 이하는 버린다.
     * 주소는 "시도 시군구 [구] 읍면동 [리] 번지 …" 순서이므로 시군구 바로 다음 낱말만 동네로 본다.
     * 뒤쪽의 건물 동("101동")이나 "사거리" 같은 말을 동네로 읽지 않는다.
     */
    fun place(address: String): Triple<String, String, Boolean>? {
        val tokens = address.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.map(::shortRegion)
        if (tokens.isEmpty()) return null
        val sgStart = tokens.indexOfFirst { sigunguToken.matches(it) }
        val dongAt: Int
        if (sgStart >= 0) {
            var sgEnd = sgStart
            // "수원시 장안구"처럼 시 뒤에 구가 이어진다.
            while (sgEnd + 1 < tokens.size && sigunguToken.matches(tokens[sgEnd + 1])) sgEnd++
            dongAt = sgEnd + 1
            if (!isDong(tokens.getOrNull(dongAt))) {
                return Triple(tokens.subList(0, sgEnd + 1).joinToString(" "), "${tokens[sgEnd]} 일대", false)
            }
        } else {
            // 시군구가 없는 곳(세종): 시도 바로 다음 낱말.
            dongAt = if (tokens.first() in sidoShort) 1 else 0
            if (!isDong(tokens.getOrNull(dongAt))) return null
        }
        var end = dongAt
        val dong = tokens[dongAt]
        // 읍·면 뒤의 리까지 쓴다. 좌표를 못 찾으면 읍·면으로 물러선다.
        if ((dong.endsWith("읍") || dong.endsWith("면")) && tokens.getOrNull(end + 1)?.let { riToken.matches(it) && it !in notPlaces } == true) end++
        return Triple(tokens.subList(0, end + 1).joinToString(" "), "${tokens[end]} 부근", true)
    }

    private fun isDong(token: String?): Boolean = token != null && dongToken.matches(token) && token !in notPlaces

    fun shortSummary(dress: String, max: Int = 40): String =
        if (dress.length <= max) dress else dress.take(max - 1).trimEnd(',', ' ') + "…"

    private fun shortRegion(token: String) = when (token) {
        "서울특별시", "서울시" -> "서울"
        "부산광역시", "부산시" -> "부산"
        "대구광역시", "대구시" -> "대구"
        "인천광역시", "인천시" -> "인천"
        "광주광역시" -> "광주"
        "대전광역시", "대전시" -> "대전"
        "울산광역시", "울산시" -> "울산"
        "세종특별자치시" -> "세종"
        "경기도" -> "경기"
        "강원도", "강원특별자치도" -> "강원"
        "충청북도" -> "충북"
        "충청남도" -> "충남"
        "전라북도", "전북특별자치도" -> "전북"
        "전라남도" -> "전남"
        "경상북도" -> "경북"
        "경상남도" -> "경남"
        "제주특별자치도", "제주도" -> "제주"
        else -> token
    }

    fun isoDate(raw: String?): String? {
        val digits = raw?.filter { it.isDigit() }?.take(8) ?: return null
        if (digits.length != 8) return null
        val iso = "${digits.substring(0, 4)}-${digits.substring(4, 6)}-${digits.substring(6, 8)}"
        return runCatching { LocalDate.parse(iso).toString() }.getOrNull()
    }

    private fun sex(raw: String?): Sex = when (raw?.trim()) {
        "남자", "남", "1", "M", "m" -> Sex.MALE
        "여자", "여", "2", "F", "f" -> Sex.FEMALE
        else -> Sex.UNKNOWN
    }

    private fun photoUrl(item: JsonObject): String? = item.entries.firstNotNullOfOrNull { (key, value) ->
        val k = key.lowercase()
        val v = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
        if (v != null && (v.startsWith("https://") || v.startsWith("http://")) && listOf("photo", "img", "image", "file").any { k.contains(it) }) {
            v.replaceFirst("http://", "https://")
        } else {
            null
        }
    }

    private fun inlinePhoto(item: JsonObject): String? = item.entries.firstNotNullOfOrNull { (key, value) ->
        val k = key.lowercase()
        val v = (value as? JsonPrimitive)?.takeIf { it.isString }?.content
        if (v != null && v.length > 1_000 && !v.startsWith("http") && listOf("photo", "img", "image").any { k.contains(it) }) v else null
    }

    private fun stableId(vararg parts: Any?): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(parts.joinToString("|").toByteArray())
        return digest.take(10).joinToString("") { "%02x".format(it) }
    }

    private fun String.known(): String? = trim().takeIf { it.isNotEmpty() && it != "불상" && it != "null" && it != "-" }

    private fun String.squash(): String = replace(Regex("\\s+"), " ").trim()

    private fun JsonObject.str(vararg keys: String): String? = keys.firstNotNullOfOrNull { key ->
        (this[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun JsonObject.int(key: String): Int? = str(key)?.filter { it.isDigit() }?.takeIf { it.isNotEmpty() && it.length <= 3 }?.toIntOrNull()
}
