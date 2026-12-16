package app.missingwidget.core.data.repo

import app.missingwidget.core.data.db.AppDatabase
import app.missingwidget.core.data.db.SyncStateEntity
import app.missingwidget.core.data.db.toEntity
import app.missingwidget.core.data.db.toModel
import app.missingwidget.core.model.WallpaperState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncStateRepository @Inject constructor(db: AppDatabase) {
    private val dao = db.syncStateDao()

    val state: Flow<SyncStateEntity> = dao.observe().map { it ?: SyncStateEntity() }

    suspend fun get(): SyncStateEntity = dao.get() ?: SyncStateEntity()

    suspend fun update(transform: (SyncStateEntity) -> SyncStateEntity) = dao.put(transform(get()))

    suspend fun clear() = dao.clear()
}

@Singleton
class WallpaperStateRepository @Inject constructor(db: AppDatabase) {
    private val dao = db.wallpaperStateDao()

    suspend fun get(): WallpaperState = dao.get()?.toModel() ?: WallpaperState()

    suspend fun put(state: WallpaperState) = dao.put(state.toEntity())
}
