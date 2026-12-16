package app.missingwidget.core.data.api

import app.missingwidget.core.model.NearbyRequest
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpMissingApiTest {
    private val server = MockWebServer()
    private lateinit var api: HttpMissingApi

    @BeforeTest
    fun setUp() {
        server.start()
        api = HttpMissingApi(server.url("/").toString(), OkHttpClient(), Json { ignoreUnknownKeys = true })
    }

    @AfterTest
    fun tearDown() = server.close()

    @Test
    fun nearbySendsCoordinatesInBodyNotUrl() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"version":3,"generatedAt":1,"cases":[]}""").build())

        val response = api.nearby(NearbyRequest(lat = 37.55, lng = 126.9, radiusKm = 5, installId = "i"))

        val recorded = server.takeRequest()
        assertEquals("POST", recorded.method)
        assertEquals("/v1/nearby", recorded.url.encodedPath)
        assertTrue(recorded.url.query.isNullOrEmpty())
        val body = recorded.body?.utf8().orEmpty()
        assertTrue(body.contains("\"lat\":37.55"))
        assertFalse(recorded.url.toString().contains("37.55"))
        assertEquals(3, response.version)
    }

    @Test
    fun changesPassesVersion() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"version":9,"removed":["a"]}""").build())
        val response = api.changes(since = 7)
        assertEquals("7", server.takeRequest().url.queryParameter("since"))
        assertEquals(listOf("a"), response.removed)
    }

    @Test
    fun httpErrorsBecomeApiException() = runTest {
        server.enqueue(MockResponse.Builder().code(503).build())
        val error = assertFailsWith<ApiException> { api.config() }
        assertEquals(503, error.code)
    }
}
