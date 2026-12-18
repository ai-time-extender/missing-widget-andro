plugins {
    id("com.android.application") version "9.5.0"
}

android {
    namespace = "app.missingwidget.demo.gpskeeper"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "app.missingwidget.demo.gpskeeper"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1"
    }
}

dependencies {
    implementation("com.google.android.gms:play-services-location:21.3.0")
}
