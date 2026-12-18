package app.missingwidget.demo.gpskeeper;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** 위치 포그라운드 서비스는 앱이 화면에 있을 때만 시작할 수 있어서, 잠깐 떴다가 서비스만 남기고 닫힌다. */
public class StartActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        startForegroundService(new Intent(this, KeeperService.class));
        finish();
    }
}
