// 서버와 앱이 함께 쓰는 순수 Kotlin 모듈: 데이터 모델과 화면에 무엇을 보여줄지 정하는 규칙.
// Android에 의존하지 않으므로 JVM 단위 테스트만으로 검증한다.
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    api(libs.kotlinx.serialization.json)
    testImplementation(libs.kotlin.test.junit)
}
