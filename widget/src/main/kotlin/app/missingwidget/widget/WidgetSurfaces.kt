package app.missingwidget.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.glance.appwidget.updateAll
import app.missingwidget.core.data.surface.SurfaceRefresher
import app.missingwidget.core.data.surface.WidgetPinRequester
import app.missingwidget.core.model.SyncReason
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import javax.inject.Inject

class WidgetSurfaceRefresher @Inject constructor(
    @ApplicationContext private val context: Context,
) : SurfaceRefresher {
    override suspend fun refresh(reason: SyncReason) {
        NearbyWidget().updateAll(context)
    }

    /** DB를 비운 뒤 호출되므로, 다시 그리면 "위치 없음" 또는 빈 상태가 된다. */
    override suspend fun clear() {
        NearbyWidget().updateAll(context)
    }
}

class AppWidgetPinRequester @Inject constructor(
    @ApplicationContext private val context: Context,
) : WidgetPinRequester {
    private val manager get() = AppWidgetManager.getInstance(context)
    private val provider get() = ComponentName(context, NearbyWidgetReceiver::class.java)

    override fun isSupported(): Boolean = manager.isRequestPinAppWidgetSupported

    override fun requestPin(): Boolean = isSupported() && manager.requestPinAppWidget(provider, null, null)

    override fun hasAnyWidget(): Boolean = manager.getAppWidgetIds(provider).isNotEmpty()
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WidgetModule {
    @Binds
    @IntoSet
    abstract fun refresher(impl: WidgetSurfaceRefresher): SurfaceRefresher

    @Binds
    abstract fun pinRequester(impl: AppWidgetPinRequester): WidgetPinRequester
}
