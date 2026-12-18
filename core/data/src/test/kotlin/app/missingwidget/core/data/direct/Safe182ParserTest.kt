package app.missingwidget.core.data.direct

import app.missingwidget.core.model.Sex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 공개 문서의 항목 이름으로 만든 응답. 인물은 모두 가상이다. */
class Safe182ParserTest {
    private val sample = """
        {"result":"00","msg":"정상","totalCount":3,"list":[
          {"occrde":"20261214","alldressingDscd":"노란색 우비,  남색 바지","ageNow":8,"age":8,"writngTrgetDscd":"010",
           "sexdstnDscd":"남자","occrAdres":"서울특별시 마포구 망원동 123-4 앞","nm":"홍길동","height":125,"frmDscd":"마른",
           "faceshpeDscd":"둥근형","hairshpeDscd":"불상"},
          {"occrde":"2026-12-10","alldressingDscd":"불상","ageNow":81,"age":79,"sexdstnDscd":"여자",
           "occrAdres":"경기도 성남시 분당구","nm":"김영희","msspsnIdntfccd":"A123"},
          {"occrde":"","age":5,"occrAdres":"서울시 종로구 혜화동","nm":"이름"}
        ]}
    """.trimIndent()

    @Test
    fun readsWeightAndTargetType() {
        val body = """{"result":"00","list":[{"occrde":"20261214","age":79,"occrAdres":"경기도 성남시 분당구 정자동","nm":"김영희","bdwgh":"45","writngTrgetDscd":"070"}]}"""
        val r = Safe182Parser.parse(body, fromAlert = false).records.single()
        assertEquals(45, r.weightKg)
        assertEquals("치매 환자", r.target)
        assertEquals("아동(18세 미만)", Safe182Parser.target("010"))
        assertNull(Safe182Parser.target("080"), "불상은 보여주지 않는다")
    }

    @Test
    fun missingNameBecomesUnknown() {
        val body = """{"result":"00","list":[{"occrde":"20261214","age":8,"occrAdres":"서울특별시 마포구 망원동"}]}"""
        assertEquals("이름 미상", Safe182Parser.parse(body, fromAlert = false).records.single().name)
    }

    @Test
    fun parsesDocumentedFields() {
        val page = Safe182Parser.parse(sample, fromAlert = false)
        assertEquals(3, page.totalCount)
        assertEquals(3, page.rawCount)
        assertEquals(2, page.records.size, "발생일이 없는 건은 건너뛴다")

        val a = page.records[0]
        assertEquals("홍길동", a.name, "이름은 가리지 않고 그대로 쓴다")
        assertEquals(8, a.ageAtMissing)
        assertNull(a.ageNow, "현재 나이가 같으면 따로 두지 않는다")
        assertEquals(Sex.MALE, a.sex)
        assertEquals("2026-12-14", a.occurredOn)
        assertEquals("서울 마포구 망원동", a.area)
        assertEquals("망원동 부근", a.areaLabel)
        assertTrue(a.dongLevel)
        assertEquals("노란색 우비, 남색 바지", a.dressFull)
        assertEquals(125, a.heightCm)
        assertEquals("서울 마포구 망원동 123-4 앞", a.address, "상세에는 번지까지 그대로")
        assertEquals("마른, 둥근형", a.bodyFeatures, "불상은 뺀다")
        assertTrue(a.id.startsWith("s182-"))

        val b = page.records[1]
        assertEquals("김영희", b.name)
        assertEquals(81, b.ageNow)
        assertEquals(Sex.FEMALE, b.sex)
        assertEquals("2026-12-10", b.occurredOn)
        assertEquals("경기 성남시 분당구", b.area)
        assertEquals("분당구 일대", b.areaLabel)
        assertEquals(false, b.dongLevel)
        assertEquals("옷차림 정보 없음", b.dressFull)
        assertEquals("s182-A123", b.id)
        assertEquals("https://www.safe182.go.kr/api/lcm/imgView.do?msspsnIdntfccd=A123", b.photoUrl)
    }

    @Test
    fun idIsStableWithoutCode() {
        val first = Safe182Parser.parse(sample, fromAlert = false).records[0].id
        val again = Safe182Parser.parse(sample, fromAlert = true).records[0].id
        assertEquals(first, again)
    }

    @Test
    fun recordsFieldNamesOnly() {
        val fields = Safe182Parser.parse(sample, fromAlert = false).fieldNames
        assertTrue("occrde" in fields && "nm" in fields)
        assertTrue(fields.none { it.contains("홍길동") })
    }

    @Test
    fun errorCodesFail() {
        val e = assertFailsWith<Safe182Exception> {
            Safe182Parser.parse("""{"result":"80","msg":"일일 조회 건수 초과"}""", fromAlert = false)
        }
        assertEquals("80", e.code)
        assertFailsWith<Safe182Exception> { Safe182Parser.parse("<html>점검 중</html>", fromAlert = false) }
        assertFailsWith<Safe182Exception> { Safe182Parser.parse("not json", fromAlert = false) }
    }

    @Test
    fun emptyListIsFine() {
        val page = Safe182Parser.parse("""{"result":"00","msg":"정상","totalCount":0,"list":[]}""", fromAlert = true)
        assertEquals(0, page.records.size)
    }

    @Test
    fun findsPhotoUrlField() {
        val body = """{"result":"00","list":[{"occrde":"20261201","age":"12","occrAdres":"부산광역시 해운대구 우동","nm":"박","tknphotoFile":"http://www.safe182.go.kr/x.jpg"}]}"""
        val r = Safe182Parser.parse(body, fromAlert = false).records.single()
        assertEquals("https://www.safe182.go.kr/x.jpg", r.photoUrl)
        assertEquals("우동 부근", r.areaLabel)
        assertEquals("부산 해운대구 우동", r.area)
    }

    @Test
    fun shortensLongDress() {
        val long = "가".repeat(60)
        assertEquals(40, Safe182Parser.shortSummary(long).length)
    }

    @Test
    fun buildingDongAndCrossroadsAreNotNeighbourhoods() {
        // 외부 검토: "101동", "사거리"를 동네로 읽던 문제.
        assertEquals(
            Triple("서울 마포구 망원동", "망원동 부근", true),
            Safe182Parser.place("서울특별시 마포구 망원동 123-4 가상아파트 101동"),
        )
        assertEquals(Triple("서울 마포구", "마포구 일대", false), Safe182Parser.place("서울특별시 마포구 월드컵로 사거리"))
        assertEquals(Triple("서울 마포구", "마포구 일대", false), Safe182Parser.place("서울특별시 마포구 101동"))
    }

    @Test
    fun cityWithDistrictAndVillage() {
        assertEquals(Triple("경기 수원시 장안구 정자동", "정자동 부근", true), Safe182Parser.place("경기도 수원시 장안구 정자동 1"))
        assertEquals(Triple("경북 청송군 진보면 진안리", "진안리 부근", true), Safe182Parser.place("경상북도 청송군 진보면 진안리 12"))
        assertEquals(Triple("세종 조치원읍", "조치원읍 부근", true), Safe182Parser.place("세종특별자치시 조치원읍 2"))
    }

    @Test
    fun responsesWithoutListAreErrorsUnlessZero() {
        // 외부 검토 R01·R02·R03: 빈 객체, 총건수만 있고 목록 없음, 숫자 배열을 0건 성공으로 보지 않는다.
        assertEquals("NOLIST", assertFailsWith<Safe182Exception> { Safe182Parser.parse("{}", fromAlert = false) }.code)
        assertEquals("NOLIST", assertFailsWith<Safe182Exception> { Safe182Parser.parse("""{"result":"00","totalCount":25}""", false) }.code)
        assertEquals("LIST", assertFailsWith<Safe182Exception> { Safe182Parser.parse("""{"result":"00","totalCount":3,"list":[1,2,3]}""", false) }.code)
        assertTrue(Safe182Parser.parse("""{"result":"00","totalCount":0}""", false).records.isEmpty())
    }
}
