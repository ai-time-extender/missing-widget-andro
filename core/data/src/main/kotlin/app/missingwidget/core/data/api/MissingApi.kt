package app.missingwidget.core.data.api

import app.missingwidget.core.model.CaseDetail
import app.missingwidget.core.model.ChangesResponse
import app.missingwidget.core.model.ConsentRecord
import app.missingwidget.core.model.NearbyRequest
import app.missingwidget.core.model.NearbyResponse
import app.missingwidget.core.model.PhotoSize
import app.missingwidget.core.model.RemoteConfig

/** 설계서 "API 목록". 위치가 들어가는 것은 nearby 하나뿐이다. */
interface MissingApi {
    /** 예시 데이터로 도는 중인지. 화면에 띠를 띄우는 데 쓴다. */
    val isDemo: Boolean

    suspend fun nearby(request: NearbyRequest): NearbyResponse
    suspend fun changes(since: Long): ChangesResponse
    suspend fun caseDetail(id: String): CaseDetail
    suspend fun photo(token: String, size: PhotoSize): ByteArray
    suspend fun config(): RemoteConfig
    suspend fun recordConsent(record: ConsentRecord)
}

class ApiException(val code: Int, message: String) : Exception(message)
