package app.missingwidget.core.data.direct

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 외부 검토(0.2.0) R04~R06: 여러 쪽 받기를 끝까지, 겹치지 않게. 인물은 모두 가상이다. */
class Safe182CollectorTest {
    private fun row(i: Int) =
        """{"msspsnIdntfccd":"${100000 + i}","occrde":"20261201","age":9,"nm":"사람$i","occrAdres":"서울특별시 마포구 망원동"}"""

    private fun page(total: Int?, rows: IntRange): Safe182Page {
        val list = rows.joinToString(",") { row(it) }
        val head = if (total != null) "\"totalCount\":$total," else ""
        return Safe182Parser.parse("""{"result":"00",$head"list":[$list]}""", fromAlert = false)
    }

    @Test
    fun shortFirstPageStillReadsUntilTotal() {
        val c = Safe182Collector(pageSize = 100, maxPages = 10)
        assertTrue(c.add(page(250, 0 until 50)))
        assertTrue(c.add(page(250, 50 until 100)))
        assertTrue(c.add(page(250, 100 until 150)))
        assertTrue(c.add(page(250, 150 until 200)))
        assertFalse(c.add(page(250, 200 until 250)))
        val done = c.finish()
        assertEquals(250, done.records.size)
        assertNull(done.incomplete)
    }

    @Test
    fun pageLimitIsReportedAsPartial() {
        val c = Safe182Collector(pageSize = 100, maxPages = 5)
        var n = 0
        while (c.add(page(501, n * 100 until (n + 1) * 100))) n++
        val done = c.finish()
        assertEquals(500, done.records.size)
        assertEquals("501건 중 500건만 받았어요", done.incomplete)
    }

    @Test
    fun repeatedPageStopsWithoutDoubleCounting() {
        val c = Safe182Collector(pageSize = 100, maxPages = 10)
        assertTrue(c.add(page(200, 0 until 100)))
        assertFalse(c.add(page(200, 0 until 100)))
        val done = c.finish()
        assertEquals(100, done.records.size)
        assertEquals(100, done.rawRows)
        assertTrue(done.incomplete!!.startsWith("같은 쪽이 되풀이돼"))
    }

    @Test
    fun totalWithoutRowsFails() {
        val c = Safe182Collector(pageSize = 100, maxPages = 10)
        c.add(page(30, IntRange.EMPTY))
        assertEquals("EMPTY", assertFailsWith<Safe182Exception> { c.finish() }.code)
    }

    @Test
    fun withoutTotalShortPageEnds() {
        val c = Safe182Collector(pageSize = 100, maxPages = 10)
        assertFalse(c.add(page(null, 0 until 7)))
        assertNull(c.finish().incomplete)
    }
}
