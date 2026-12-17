plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// google-services.json이 있을 때만 Firebase 설정을 붙인다. 없으면 FCM 없이(주기 동기화만) 돈다.
if (file("google-services.json").exists()) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
}

android {
    namespace = "app.missingwidget"
    // Compose 1.13·Coil 3.7이 37.1 이상을 요구한다(targetSdk와는 별개).
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "app.missingwidget"
        minSdk = 26
        targetSdk = 36
        // 릴리스 워크플로가 태그(v1.2.3)에서 -PappVersionName=1.2.3 -PappVersionCode=10203 으로 넣는다.
        versionCode = providers.gradleProperty("appVersionCode").orNull?.toIntOrNull() ?: 1
        versionName = providers.gradleProperty("appVersionName").orNull ?: "0.1.0"
    }

    // 디버그 서명을 저장소에 고정해 두어, 새 빌드를 깔 때 앱을 지우지 않고 덮어쓸 수 있게 한다.
    // 디버그 전용 키라 비밀이 아니다.
    // 배포용 서명 키는 저장소에 두지 않는다. 릴리스 워크플로가 Actions 비밀값(RELEASE_KEYSTORE_BASE64,
    // RELEASE_KEYSTORE_PASSWORD)을 파일로 풀어 RELEASE_KEYSTORE_PATH로 넘긴다. 없으면 서명 없는 릴리스 APK가 나온다.
    val releaseKeystore = providers.environmentVariable("RELEASE_KEYSTORE_PATH").orNull?.let { file(it) }?.takeIf { it.exists() }
    // 붙여 넣을 때 딸려 온 줄바꿈·공백은 비밀번호가 아니므로 떼어 낸다.
    val releasePassword = providers.environmentVariable("RELEASE_KEYSTORE_PASSWORD").orNull?.trim()?.takeIf { it.isNotEmpty() }
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (releaseKeystore != null && releasePassword != null) {
            create("release") {
                storeFile = releaseKeystore
                storeType = "pkcs12"
                storePassword = releasePassword
                keyAlias = "release"
                keyPassword = releasePassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
}

dependencies {
    implementation(project(":core:ui"))
    implementation(project(":core:sync"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:cases"))
    implementation(project(":feature:settings"))
    implementation(project(":widget"))
    implementation(project(":lockscreen"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp(libs.androidx.hilt.compiler)
}
