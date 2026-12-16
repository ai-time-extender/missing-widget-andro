package app.missingwidget.core.sync

import android.content.Context
import app.missingwidget.core.data.settings.SettingsRepository
import app.missingwidget.core.sync.location.LocationTracker
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Clock

/** 리시버와 서비스는 생성자 주입이 안 되므로 이 진입점으로 꺼내 쓴다. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface SyncEntryPoint {
    fun scheduler(): SyncScheduler
    fun settings(): SettingsRepository
    fun locationTracker(): LocationTracker
    fun clock(): Clock

    companion object {
        fun get(context: Context): SyncEntryPoint =
            EntryPointAccessors.fromApplication(context.applicationContext, SyncEntryPoint::class.java)
    }
}
