package app.missingwidget.core.data.address

import app.missingwidget.core.data.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** 주소 검색 결과 한 줄. 좌표는 동네를 고르는 데만 쓰고 저장하지 않는다. */
data class AddressHit(
    /** 보여 줄 주소(도로명이 있으면 도로명). */
    val label: String,
    /** 함께 보여 줄 지번 주소. */
    val jibun: String?,
    /** 행정동 코드(10자리)와 이름. */
    val hCode: String?,
    val hName: String?,
    /** 시군구 코드(5자리). */
    val sigunguCode: String?,
    val lat: Double,
    val lng: Double,
)

class AddressSearchException(message: String) : Exception(message)

/**
 * 카카오 주소 검색(도로명·지번). 동네 정하기에서만 쓴다.
 * 입력한 주소가 카카오로 가므로 화면에 그렇게 알리고, 결과의 정확한 좌표는 저장하지 않는다.
 * 키가 APK에 들어가므로 배포용은 서버를 거쳐야 한다(릴리스 빌드에는 키를 넣지 않는다).
 */
@Singleton
class KakaoAddressSearch @Inject constructor(private val client: OkHttpClient) {
    private val json = Json { ignoreUnknownKeys = true }

    val isConfigured: Boolean get() = BuildConfig.KAKAO_REST_API_KEY.isNotBlank()

    suspend fun search(query: String): List<AddressHit> {
        if (!isConfigured) throw AddressSearchException("도로명 검색 키가 없는 빌드예요")
        val url = ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("query", query.trim())
            .addQueryParameter("size", "15")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "KakaoAK ${BuildConfig.KAKAO_REST_API_KEY}")
            .get()
            .build()
        val body = withContext(Dispatchers.IO) {
            try {
                client.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> response.body.string()
                        response.code == 401 -> throw AddressSearchException("카카오 키가 맞지 않아요")
                        response.code == 403 -> throw AddressSearchException("카카오맵 사용 설정이 꺼져 있거나 권한이 없어요")
                        response.code == 429 -> throw AddressSearchException("잠시 뒤에 다시 검색해 주세요")
                        response.code == 400 -> throw AddressSearchException("오늘 검색 한도를 넘었거나 검색어가 잘못됐어요")
                        else -> throw AddressSearchException("주소 검색 실패(HTTP ${response.code})")
                    }
                }
            } catch (e: IOException) {
                throw AddressSearchException("인터넷 연결을 확인해 주세요")
            }
        }
        return parse(body)
    }

    internal fun parse(body: String): List<AddressHit> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrElse { throw AddressSearchException("검색 결과를 읽지 못했어요") }
        return (root["documents"] as? JsonArray).orEmpty().mapNotNull { el ->
            val doc = el as? JsonObject ?: return@mapNotNull null
            val road = doc["road_address"] as? JsonObject
            val addr = doc["address"] as? JsonObject
            val lat = doc.str("y")?.toDoubleOrNull() ?: return@mapNotNull null
            val lng = doc.str("x")?.toDoubleOrNull() ?: return@mapNotNull null
            val hCode = addr?.str("h_code")
            val roadName = road?.str("address_name")
            val building = road?.str("building_name")
            val label = roadName?.let { if (building != null) "$it ($building)" else it }
                ?: doc.str("address_name")
                ?: return@mapNotNull null
            AddressHit(
                label = label,
                jibun = addr?.str("address_name")?.takeIf { road != null },
                hCode = hCode,
                hName = addr?.str("region_3depth_h_name"),
                sigunguCode = (hCode ?: addr?.str("b_code"))?.takeIf { it.length >= 5 }?.take(5),
                lat = lat,
                lng = lng,
            )
        }
    }

    private fun JsonObject.str(key: String): String? =
        (this[key] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

    private companion object {
        const val ENDPOINT = "https://dapi.kakao.com/v2/local/search/address.json"
    }
}
