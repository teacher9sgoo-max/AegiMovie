plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.eom.aegimovie"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.eom.aegimovie"
        minSdk = 29          // Android 10 이상
        targetSdk = 35       // 35로 두어야 태블릿에서도 세로 고정이 유지됨
        versionCode = 1
        versionName = "1.0"
    }

    // 고정 서명 키: 빌드할 때마다 키가 바뀌면 업데이트 설치가 막히므로 저장소 안의 키를 쓴다 (비공개 저장소 필수)
    signingConfigs {
        create("eom") {
            storeFile = file("aegimovie.jks")
            storePassword = "aegimovie-eom"
            keyAlias = "aegimovie"
            keyPassword = "aegimovie-eom"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("eom")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
}

dependencies {
    val camerax = "1.5.1"
    val media3 = "1.5.1"

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-video:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    implementation("androidx.media3:media3-transformer:$media3")
    implementation("androidx.media3:media3-effect:$media3")
    implementation("androidx.media3:media3-common:$media3")
    implementation("androidx.media3:media3-exoplayer:$media3") // 앱 안 장면별 재생
    implementation("androidx.media3:media3-ui:$media3")
}
