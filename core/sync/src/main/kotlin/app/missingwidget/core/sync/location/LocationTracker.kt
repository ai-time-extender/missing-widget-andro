package app.missingwidget.core.sync.location

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import app.missingwidget.core.model.LatLng
import app.missingwidget.core.model.coarse
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 현재 위치 따라가기. 상시 추적하지 않는다.
 * 1km 이상 움직였을 때만 깨우는 저전력 요청을 PendingIntent로 걸어 둔다.
 * 대략 위치(ACCESS_COARSE_LOCATION)만 쓰고 정밀 위치는 요청하지 않는다.
 */
@Singleton
class LocationTracker @Inject constructor(@ApplicationContext private val context: Context) {
    private val client by lazy { LocationServices.getFusedLocationProviderClient(context) }

    fun hasCoarse(): Boolean = granted(Manifest.permission.ACCESS_COARSE_LOCATION)

    /** 위젯은 앱이 화면에 없을 때 갱신되므로 "항상 허용"이 필요하다. */
    fun hasBackground(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else hasCoarse()

    @SuppressLint("MissingPermission")
    fun start() {
        if (!hasCoarse()) return
        val request = LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, TimeUnit.MINUTES.toMillis(15))
            .setMinUpdateDistanceMeters(MIN_DISTANCE_METERS)
            .setMinUpdateIntervalMillis(TimeUnit.MINUTES.toMillis(5))
            .setMaxUpdateDelayMillis(TimeUnit.MINUTES.toMillis(30))
            .build()
        client.requestLocationUpdates(request, pendingIntent())
    }

    fun stop() {
        client.removeLocationUpdates(pendingIntent())
    }

    /** 앱 화면이 열려 있을 때 한 번 받는 대략 위치. 소수점 둘째 자리로 잘라 돌려준다. */
    @SuppressLint("MissingPermission")
    suspend fun currentCoarse(): LatLng? {
        if (!hasCoarse()) return null
        val request = CurrentLocationRequest.Builder()
            .setPriority(Priority.PRIORITY_BALANCED_POWER_ACCURACY)
            .setMaxUpdateAgeMillis(TimeUnit.MINUTES.toMillis(10))
            .build()
        val location = runCatching { client.getCurrentLocation(request, null).await() }.getOrNull()
            ?: runCatching { client.lastLocation.await() }.getOrNull()
            ?: return null
        return LatLng(location.latitude, location.longitude).coarse()
    }

    private fun pendingIntent(): PendingIntent {
        val intent = Intent(context, LocationUpdateReceiver::class.java).setAction(LocationUpdateReceiver.ACTION)
        // 위치 결과를 채워 넣어야 하므로 MUTABLE이어야 한다.
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
    }

    private fun granted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    private companion object {
        const val MIN_DISTANCE_METERS = 1_000f
    }
}
