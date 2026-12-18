// 시연 영상 녹화에만 쓰는 보조 앱. 앱 빌드(루트 settings.gradle.kts)에는 들어가지 않는다.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "gps-keeper"
