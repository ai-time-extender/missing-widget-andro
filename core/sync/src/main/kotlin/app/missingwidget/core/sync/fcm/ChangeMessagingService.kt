package app.missingwidget.core.sync.fcm

import android.content.Context
import android.util.Log
import app.missingwidget.core.model.ChangeSignal
import app.missingwidget.core.model.SyncReason
import app.missingwidget.core.sync.SyncEntryPoint
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * 변경 신호 수신. 모든 기기가 같은 토픽으로 같은 내용을 받고, 내 위치와 관련 있는지는 기기가 판단한다.
 * 기기 토큰은 서버로 보내지 않는다.
 */
class ChangeMessagingService : FirebaseMessagingService() {
    override fun onMessageReceived(message: RemoteMessage) {
        val signal = ChangeSignal.fromData(message.data)
        SyncEntryPoint.get(this).scheduler().requestSync(SyncReason.FCM, signal)
    }

    override fun onNewToken(token: String) {
        Topics.subscribe(this)
    }
}

object Topics {
    const val CHANGES = "changes-v1"

    /** google-services.json이 없는 개발 빌드에서는 Firebase가 초기화되지 않으므로 건너뛴다. */
    fun subscribe(context: Context) {
        if (FirebaseApp.getApps(context).isEmpty()) {
            Log.i("Topics", "Firebase 설정이 없어 변경 신호 구독을 건너뜁니다")
            return
        }
        FirebaseMessaging.getInstance().subscribeToTopic(CHANGES)
    }

    fun unsubscribe(context: Context) {
        if (FirebaseApp.getApps(context).isEmpty()) return
        FirebaseMessaging.getInstance().unsubscribeFromTopic(CHANGES)
    }
}
