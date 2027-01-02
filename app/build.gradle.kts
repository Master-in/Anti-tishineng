plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.runcraft.app"
    // 与 QingYou 相同：Miuix 0.9.5-rc05 的 AAR 元数据要求 compileSdk 37.2
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }
    // 固定 NDK：提供 llvm-strip，release 打包时剥离 .so 调试符号（消除 Unable to strip 警告）
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.anti.tishineng"
        minSdk = 33
        targetSdk = 33
        versionCode = 32000
        versionName = "3.2.0"
        ndk {
            // 现代设备均为 64 位；去掉 armeabi-v7a 可省约 9.7MB
            abiFilters.add("arm64-v8a")
        }
    }

    signingConfigs {
        // 调试签名。注意：libtsnsecret.so 内嵌的签名校验 MD5 已改为 release 证书 MD5
        // （BB:14:AF:0B:DA:6E:DD:2F:45:A6:21:0E:13:2D:CC:F3），用 debug 签名构建的 APK 无法通过 native 校验。
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
            enableV4Signing = true
        }
        // 发布签名：keystore/release.keystore（不入库；由 CI 从 GitHub Secrets 还原）
        val releaseStore = rootProject.file("keystore/release.keystore")
        if (releaseStore.exists()) {
            create("release") {
                storeFile = releaseStore
                storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("RELEASE_KEY_ALIAS") ?: "release"
                keyPassword = System.getenv("RELEASE_KEY_PASSWORD") ?: ""
                // 四种 APK 签名方案全部启用：
                //   v1 JAR 签名（META-INF/*.SF/*.RSA）、v2 整包签名、v3（含密钥轮换）、
                //   v4 流式/增量签名（生成旁路文件 app-release.apk.idsig，需与 APK 一起分发）
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
                enableV4Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        // 直接分发 APK：压缩 DEX 以减小下载量；安装后 ART 仍可能展开代码。
        dex {
            useLegacyPackaging = true
        }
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
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.11.0")
    implementation("androidx.navigationevent:navigationevent-compose:1.2.0")

    // Miuix 0.9.5-rc05（与 QingYou 同一版本）
    implementation("top.yukonga.miuix.kmp:miuix-ui-android:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-glass-android:0.9.5-rc05")
    implementation("top.yukonga.miuix.kmp:miuix-icons-symbol-android:0.9.5-rc05")

    // 只使用二维底图和覆盖物；初始居中使用 Android 系统单次定位。
    implementation("com.amap.api:map2d:6.0.0")

    testImplementation("junit:junit:4.13.2")
}
