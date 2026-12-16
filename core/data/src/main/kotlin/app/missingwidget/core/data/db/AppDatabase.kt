package app.missingwidget.core.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [CaseEntity::class, CaseOriginRef::class, SyncStateEntity::class, WallpaperStateEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun caseDao(): CaseDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun wallpaperStateDao(): WallpaperStateDao

    companion object {
        const val NAME = "missing-widget.db"
    }
}
