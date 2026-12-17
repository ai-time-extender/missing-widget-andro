package app.missingwidget.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [CaseEntity::class, CaseOriginRef::class, SyncStateEntity::class, WallpaperStateEntity::class],
    version = 2,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun caseDao(): CaseDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun wallpaperStateDao(): WallpaperStateDao

    companion object {
        const val NAME = "missing-widget.db"

        /**
         * 1 → 2: 실패 시각, 일부 확인 여부, 근처를 받은 기준, 잠금화면 카드 지문을 더한다.
         * 표를 지우고 다시 만들면 잠금화면에 카드가 떠 있다는 기록까지 사라져 복원하지 못하므로 열만 더한다.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE sync_state ADD COLUMN lastFailureAt INTEGER")
                db.execSQL("ALTER TABLE sync_state ADD COLUMN partial INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE sync_state ADD COLUMN coverageKey TEXT")
                db.execSQL("ALTER TABLE wallpaper_state ADD COLUMN renderedSignature TEXT")
            }
        }
    }
}
