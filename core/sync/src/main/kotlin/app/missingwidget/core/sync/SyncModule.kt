package app.missingwidget.core.sync

import app.missingwidget.core.data.surface.SurfaceRefresher
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.Multibinds

/** 위젯·잠금화면 모듈이 없는 빌드에서도 빈 집합으로 주입되게 선언만 해 둔다. */
@Module
@InstallIn(SingletonComponent::class)
abstract class SyncModule {
    @Multibinds
    abstract fun surfaceRefreshers(): Set<SurfaceRefresher>
}
