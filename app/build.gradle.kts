plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.runcraft.app"
    // 与 QingYou 相同：Miuix 0.9.5-rc05 的 AAR 元数据要求 compileSdk 37.2
    compileSdkVersion("android-37.2")

    defaultConfig {
        applicationId = "com.anti.tishineng"
        minSdk = 33
        targetSdk = 30
        versionCode = 20271
        versionName = "2.0.27.1"
        ndk {
            abiFilters.add("arm64-v8a")
            abiFilters.add("armeabi-v7a")
        }
    }

    signingConfigs {
        // 与原 build.ps1 使用同一把 debug 签名（libtsnsecret.so 已按该证书 MD5 打补丁）
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.navigationevent:navigationevent-compose:1.2.0")

    // Miuix 0.9.5-rc05（与 QingYou 同一版本）
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol-android:0.9.5-rc05")

    // 高德 3D 地图 SDK（本地 jar）
    implementation(files("libs/3dmap-10.0.600.jar"))
}
