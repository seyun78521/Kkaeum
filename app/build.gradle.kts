plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp) // Room 이 DB 코드를 자동으로 만들 때 쓰는 도구
    alias(libs.plugins.google.services) // google-services.json 을 읽어 Firebase 설정을 만들어 주는 플러그인
}

android {
    namespace = "com.example.myalarm"
    compileSdk {
        // Compose 1.13 이상이 Android API 37.1 로 컴파일되기를 요구한다
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        // google-services.json 이 com.example.androidlab 으로 등록되어 있어서 applicationId 를 맞춘다.
        // (코드 패키지 namespace 는 com.example.myalarm 그대로)
        applicationId = "com.example.androidlab"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)

    // 화면(Compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.material3)

    // 카메라로 찍은 문제 글자 인식 (영어 + 한국어)
    implementation(libs.mlkit.text.recognition.korean)
    implementation(libs.mlkit.text.recognition.latin)
    implementation(libs.androidx.exifinterface)

    // 문제 DB (Room)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // 문제 공유 (Firebase 익명 로그인 + Firestore)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.kotlinx.coroutines.play.services)

    // 알람 문제를 소리로 읽어 주는 TTS 는 안드로이드 기본 기능이라 라이브러리가 따로 필요 없다

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
