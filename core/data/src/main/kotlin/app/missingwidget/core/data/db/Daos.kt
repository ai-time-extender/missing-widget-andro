package app.missingwidget.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class CaseDao {
    @Query("SELECT * FROM cases")
    abstract fun observeAll(): Flow<List<CaseEntity>>

    @Query("SELECT * FROM cases")
    abstract suspend fun all(): List<CaseEntity>

    @Query(
        "SELECT c.* FROM cases c INNER JOIN case_origins o ON o.caseId = c.id " +
            "WHERE o.origin IN (:origins) ORDER BY o.rank",
    )
    abstract fun observeForOrigins(origins: List<String>): Flow<List<CaseEntity>>

    @Query(
        "SELECT c.* FROM cases c INNER JOIN case_origins o ON o.caseId = c.id " +
            "WHERE o.origin IN (:origins) ORDER BY o.rank",
    )
    abstract suspend fun forOrigins(origins: List<String>): List<CaseEntity>

    @Query("SELECT * FROM cases WHERE id = :id")
    abstract fun observeById(id: String): Flow<CaseEntity?>

    @Query("SELECT * FROM cases WHERE id = :id")
    abstract suspend fun byId(id: String): CaseEntity?

    @Upsert
    abstract suspend fun upsert(cases: List<CaseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertOrigins(refs: List<CaseOriginRef>)

    @Query("DELETE FROM case_origins WHERE origin = :origin")
    abstract suspend fun clearOrigin(origin: String)

    @Query("DELETE FROM case_origins WHERE origin NOT IN (:keep)")
    abstract suspend fun clearOriginsExcept(keep: List<String>)

    @Query("DELETE FROM cases WHERE id IN (:ids)")
    abstract suspend fun deleteByIds(ids: List<String>)

    @Query("SELECT id FROM cases WHERE id NOT IN (SELECT caseId FROM case_origins)")
    abstract suspend fun orphanIds(): List<String>

    @Query("DELETE FROM cases")
    abstract suspend fun clear()

    /** 한 기준점의 근접 목록을 응답 그대로 맞춘다. 다른 기준점에도 없는 건은 orphanIds로 찾아 지운다. */
    @Transaction
    open suspend fun replaceOrigin(origin: String, cases: List<CaseEntity>) {
        upsert(cases)
        clearOrigin(origin)
        insertOrigins(cases.mapIndexed { index, case -> CaseOriginRef(case.id, origin, index) })
    }
}

@Dao
interface SyncStateDao {
    @Query("SELECT * FROM sync_state WHERE id = 0")
    fun observe(): Flow<SyncStateEntity?>

    @Query("SELECT * FROM sync_state WHERE id = 0")
    suspend fun get(): SyncStateEntity?

    @Upsert
    suspend fun put(state: SyncStateEntity)

    @Query("DELETE FROM sync_state")
    suspend fun clear()
}

@Dao
interface WallpaperStateDao {
    @Query("SELECT * FROM wallpaper_state WHERE id = 0")
    suspend fun get(): WallpaperStateEntity?

    @Upsert
    suspend fun put(state: WallpaperStateEntity)
}
