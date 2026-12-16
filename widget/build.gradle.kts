plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "app.missingwidget.widget"
    // Compose 1.13·Coil 3.7이 37.1 이상을 요구한다(targetSdk와는 별개).
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":core:sync"))
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
}
