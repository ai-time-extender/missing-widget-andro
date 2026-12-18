package app.missingwidget.core.data.repo

import app.missingwidget.core.data.api.ApiException
import app.missingwidget.core.data.api.MissingApi
import app.missingwidget.core.data.db.AppDatabase
import app.missingwidget.core.data.db.toCard
import app.missingwidget.core.data.db.toEntity
import app.missingwidget.core.data.photo.PhotoStore
import app.missingwidget.core.model.CaseCard
import app.missingwidget.core.model.CaseDetail
import app.missingwidget.core.model.PhotoSize
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CaseRepository @Inject constructor(
    db: AppDatabase,
    private val api: MissingApi,
    private val photos: PhotoStore,
) {
    private val dao = db.caseDao()

    val isDemo: Boolean get() = api.isDemo

    fun observeForOrigins(origins: List<String>): Flow<List<CaseCard>> =
        dao.observeForOrigins(origins).map { list -> list.distinctBy { it.id }.map { it.toCard() } }

    suspend fun forOrigins(origins: List<String>): List<CaseCard> =
        dao.forOrigins(origins).distinctBy { it.id }.map { it.toCard() }

    suspend fun all(): List<CaseCard> = dao.all().map { it.toCard() }

    fun observeCase(id: String): Flow<CaseCard?> = dao.observeById(id).map { it?.toCard() }

    suspend fun detail(id: String): CaseDetail = api.caseDetail(id)

    fun photoFile(caseId: String, size: PhotoSize) = photos.best(caseId, size)

    /** 삭제 신호: DB 행과 사진 폴더를 먼저 지운다. */
    suspend fun remove(ids: Collection<String>) {
        if (ids.isEmpty()) return
        dao.deleteByIds(ids.toList())
        ids.forEach { photos.delete(it) }
    }

    /**
     * 근접 응답으로 기준점 하나의 목록을 맞춘다. 응답에 없는 건은 어느 기준점에도 남지 않으면 지운다.
     * 사진 토큰이 바뀌었거나 없어진 건은 네트워크를 쓰기 전에 예전 사진부터 지운다.
     */
    suspend fun replaceOrigin(origin: String, cards: List<CaseCard>) {
        dao.replaceOrigin(origin, cards.map { it.toEntity() })
        cards.forEach { photos.matchToken(it.id, it.photoToken) }
        remove(dao.orphanIds())
    }

    /** 더 이상 쓰지 않는 기준점(예: 지운 동네)의 목록을 정리한다. */
    suspend fun keepOnlyOrigins(keys: List<String>) {
        dao.clearOriginsExcept(keys.ifEmpty { listOf("") })
        remove(dao.orphanIds())
    }

    /**
     * 카드의 사진을 받아 둔다. 토큰이 바뀌면 예전 사진을 모두 지우고 새로 받으며, 새 사진을 못 받아도
     * 예전 사진으로 돌아가지 않는다. 같은 토큰이라도 12시간이 지나면 다시 받아 정정을 반영하고,
     * 제공처가 사진이 없다고 답하면(404 등) 지운다.
     */
    suspend fun ensurePhoto(card: CaseCard, size: PhotoSize, now: Long = System.currentTimeMillis()) {
        photos.matchToken(card.id, card.photoToken)
        val token = card.photoToken ?: return
        val existing = photos.existing(card.id, size)
        if (existing != null && now - existing.lastModified() < PHOTO_RECHECK_MS) return
        val bytes = try {
            api.photo(token, size)
        } catch (e: ApiException) {
            if (e.code in GONE_CODES) photos.delete(card.id)
            throw e
        }
        photos.write(card.id, size, bytes)
    }

    suspend fun clearAll() {
        dao.clear()
        photos.deleteAll()
    }

    private companion object {
        const val PHOTO_RECHECK_MS = 12 * 60 * 60 * 1000L

        /** 사진이 없어졌거나 사진이 아닌 응답. */
        val GONE_CODES = setOf(404, 410, 415, 422)
    }
}
