// 모듈 공통 플러그인 버전은 gradle/libs.versions.toml에 있다.
// AGP 9는 Kotlin을 내장하므로 org.jetbrains.kotlin.android 플러그인은 쓰지 않는다.
// 아래 Kotlin 계열 플러그인 선언이 KGP 버전을 2.5.0으로 맞춘다.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.google.services) apply false
}
