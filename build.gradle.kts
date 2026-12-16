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

// Hilt 2.61의 처리기는 kotlin-metadata-jvm 2.4까지만 읽는다. Kotlin 2.5로 만든 클래스를 읽을 수 있게
// 모든 설정에서 같은 Kotlin 버전의 kotlin-metadata-jvm을 쓰게 한다. Hilt가 따라잡으면 지운다.
val kotlinVersion: String = libs.versions.kotlin.get()
subprojects {
    configurations.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin" && requested.name == "kotlin-metadata-jvm") {
                useVersion(kotlinVersion)
                because("Kotlin $kotlinVersion 메타데이터를 Hilt 처리기가 읽어야 한다")
            }
        }
    }
}
