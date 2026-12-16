package app.missingwidget.core.data.repo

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

    /** 근접 응답으로 기준점 하나의 목록을 맞춘다. 응답에 없는 건은 어느 기준점에도 남지 않으면 지운다. */
    suspend fun replaceOrigin(origin: String, cards: List<CaseCard>) {
        dao.replaceOrigin(origin, cards.map { it.toEntity() })
        remove(dao.orphanIds())
    }

    /** 더 이상 쓰지 않는 기준점(예: 지운 동네)의 목록을 정리한다. */
    suspend fun keepOnlyOrigins(keys: List<String>) {
        dao.clearOriginsExcept(keys.ifEmpty { listOf("") })
        remove(dao.orphanIds())
    }

    suspend fun ensurePhoto(card: CaseCard, size: PhotoSize) {
        val token = card.photoToken ?: return
        if (photos.existing(card.id, size) != null) return
        photos.write(card.id, size, api.photo(token, size))
    }

    suspend fun clearAll() {
        dao.clear()
        photos.deleteAll()
    }
}
