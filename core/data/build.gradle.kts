plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// 서버 주소와 인증키는 커밋하지 않는다. 환경 변수(CI 비밀값), -P속성, local.properties 순으로 찾는다.
// 서버 주소가 있으면 서버, 없고 안전Dream 키가 있으면 폰이 직접 받는 개인 테스트 모드,
// 둘 다 없으면 가상의 예시 데이터로 돈다(화면에 "예시 데이터" 띠가 보인다).
val localProps: Map<String, String> = rootProject.file("local.properties").takeIf { it.exists() }?.readLines()
    ?.mapNotNull { line -> line.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }
    ?.toMap()
    .orEmpty()

fun setting(env: String, prop: String): String =
    providers.environmentVariable(env).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: providers.gradleProperty(prop).orNull?.trim()?.takeIf { it.isNotEmpty() }
        ?: localProps[prop]
        ?: ""

fun String.asJavaString(): String = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val apiBaseUrl = setting("MISSING_API_BASE_URL", "missingApiBaseUrl")
val safe182EsntlId = setting("SAFE182_ESNTL_ID", "safe182EsntlId")
val safe182AuthKey = setting("SAFE182_AUTH_KEY", "safe182AuthKey")
val kakaoRestApiKey = setting("KAKAO_REST_API_KEY", "kakaoRestApiKey")

android {
    namespace = "app.missingwidget.core.data"
    // Compose 1.13·Coil 3.7이 37.1 이상을 요구한다(targetSdk와는 별개).
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig {
        minSdk = 26
        buildConfigField("String", "API_BASE_URL", apiBaseUrl.asJavaString())
        buildConfigField("String", "SAFE182_ESNTL_ID", safe182EsntlId.asJavaString())
        buildConfigField("String", "SAFE182_AUTH_KEY", safe182AuthKey.asJavaString())
        buildConfigField("String", "KAKAO_REST_API_KEY", kakaoRestApiKey.asJavaString())
    }
    buildTypes {
        // 배포용 빌드에는 안전Dream 인증키를 넣지 않는다(직접 받기는 개인 테스트용).
        release {
            buildConfigField("String", "SAFE182_ESNTL_ID", "\"\"")
            buildConfigField("String", "SAFE182_AUTH_KEY", "\"\"")
            buildConfigField("String", "KAKAO_REST_API_KEY", "\"\"")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
}

dependencies {
    api(project(":core:model"))
    api(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    api(libs.androidx.datastore)
    implementation(libs.tink.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
