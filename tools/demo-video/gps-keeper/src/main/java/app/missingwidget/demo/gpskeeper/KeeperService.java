package app.missingwidget.demo.gpskeeper;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;

import com.google.android.gms.location.FusedLocationProviderClient;
import com.google.android.gms.location.LocationCallback;
import com.google.android.gms.location.LocationRequest;
import com.google.android.gms.location.LocationResult;
import com.google.android.gms.location.LocationServices;
import com.google.android.gms.location.Priority;

/** GPS를 1초마다 요청해 Google 위치 서비스가 계속 위치를 계산하게 한다. 받은 위치는 logcat(GpsKeeper)에만 남긴다. */
public class KeeperService extends Service {
    private static final String TAG = "GpsKeeper";
    private FusedLocationProviderClient fused;

    private final LocationCallback fusedCallback = new LocationCallback() {
        @Override
        public void onLocationResult(LocationResult result) {
            Location l = result.getLastLocation();
            if (l != null) Log.i(TAG, "fused " + l.getLatitude() + "," + l.getLongitude());
        }
    };

    private final LocationListener gpsListener =
            l -> Log.i(TAG, "gps " + l.getLatitude() + "," + l.getLongitude());

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("keeper", "GPS keeper", NotificationManager.IMPORTANCE_MIN));
        Notification notification = new Notification.Builder(this, "keeper")
                .setSmallIcon(android.R.drawable.ic_menu_mylocation)
                .setContentTitle("GPS keeper")
                .build();
        startForeground(1, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
        if (fused == null) {
            try {
                fused = LocationServices.getFusedLocationProviderClient(this);
                LocationRequest request = new LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000).build();
                fused.requestLocationUpdates(request, fusedCallback, Looper.getMainLooper());
                getSystemService(LocationManager.class)
                        .requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, gpsListener, Looper.getMainLooper());
                Log.i(TAG, "started");
            } catch (SecurityException e) {
                Log.e(TAG, "no location permission", e);
            }
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
