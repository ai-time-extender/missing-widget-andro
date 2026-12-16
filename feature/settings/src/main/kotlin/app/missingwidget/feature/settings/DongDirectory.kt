package app.missingwidget.feature.settings

import android.content.Context
import app.missingwidget.core.model.LatLng
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class Dong(val name: String, val sigungu: String, val sigunguCode: String, val lat: Double, val lng: Double) {
    val point get() = LatLng(lat, lng)
    val fullName get() = "$sigungu $name"
}

@Serializable
private data class DongFile(val note: String = "", val dongs: List<Dong>)

/**
 * 동네 검색. 기기 안의 목록만 찾고, 검색어를 서버로 보내지 않는다.
 * 지금은 개발용 예시 목록(assets/dongs_sample.json)이다. README의 TODO 참고.
 */
@Singleton
class DongDirectory @Inject constructor(@ApplicationContext private val context: Context) {
    private var cache: List<Dong>? = null
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(query: String): List<Dong> {
        val all = load()
        val q = query.trim()
        if (q.isEmpty()) return all.take(30)
        return all.filter { it.name.contains(q) || it.fullName.contains(q) }.take(30)
    }

    private suspend fun load(): List<Dong> = cache ?: withContext(Dispatchers.IO) {
        context.assets.open(FILE).bufferedReader().use { json.decodeFromString(DongFile.serializer(), it.readText()).dongs }
    }.also { cache = it }

    private companion object {
        const val FILE = "dongs_sample.json"
    }
}
