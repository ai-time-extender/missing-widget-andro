package app.missingwidget.core.data.api

import app.missingwidget.core.model.CaseDetail
import app.missingwidget.core.model.ChangesResponse
import app.missingwidget.core.model.ConsentRecord
import app.missingwidget.core.model.NearbyRequest
import app.missingwidget.core.model.NearbyResponse
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.RemoteConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * 서버 API 클라이언트. 근접 요청의 좌표는 URL이 아닌 본문에 담는다.
 * 요청·응답 본문을 기록하는 로깅 인터셉터는 붙이지 않는다.
 */
class HttpMissingApi(
    baseUrl: String,
    private val client: OkHttpClient,
    private val json: Json,
) : MissingApi {
    private val base: HttpUrl = baseUrl.trimEnd('/').plus("/").toHttpUrl()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    override val isDemo: Boolean = false

    override suspend fun nearby(request: NearbyRequest): NearbyResponse {
        val body = json.encodeToString(NearbyRequest.serializer(), request).toRequestBody(jsonType)
        return call(Request.Builder().url(url("v1/nearby")).post(body).build()) { json.decodeFromString(NearbyResponse.serializer(), it) }
    }

    override suspend fun changes(since: Long): ChangesResponse {
        val url = url("v1/changes").newBuilder().addQueryParameter("since", since.toString()).build()
        return call(Request.Builder().url(url).get().build()) { json.decodeFromString(ChangesResponse.serializer(), it) }
    }

    override suspend fun caseDetail(id: String): CaseDetail {
        val url = url("v1/cases").newBuilder().addPathSegment(id).build()
        return call(Request.Builder().url(url).get().build()) { json.decodeFromString(CaseDetail.serializer(), it) }
    }

    override suspend fun photo(token: String, size: PhotoSize): ByteArray = withContext(Dispatchers.IO) {
        val url = url("v1/photos").newBuilder().addPathSegment(token).addPathSegment(size.pathSegment).build()
        client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
            response.ensureSuccess()
            response.body.bytes()
        }
    }

    override suspend fun config(): RemoteConfig =
        call(Request.Builder().url(url("v1/config")).get().build()) { json.decodeFromString(RemoteConfig.serializer(), it) }

    override suspend fun recordConsent(record: ConsentRecord) {
        val body = json.encodeToString(ConsentRecord.serializer(), record).toRequestBody(jsonType)
        call(Request.Builder().url(url("v1/consents")).post(body).build()) { }
    }

    private fun url(path: String): HttpUrl = base.resolve(path) ?: error("잘못된 API 경로: $path")

    private suspend fun <T> call(request: Request, parse: (String) -> T): T = withContext(Dispatchers.IO) {
        client.newCall(request).execute().use { response ->
            response.ensureSuccess()
            parse(response.body.string())
        }
    }

    private fun Response.ensureSuccess() {
        if (!isSuccessful) throw ApiException(code, "HTTP $code")
    }
}
