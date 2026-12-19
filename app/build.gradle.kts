plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// GitHub Actions her derlemede sürüm numarasını artırır (çalıştırma numarası). Yerelde 1.
val buildNumber = (System.getenv("YAVER_BUILD") ?: "1").toInt()
val updateRepo = (project.findProperty("yaver.updateRepo") as String?) ?: "yusufcache-ops/yaver"

android {
    namespace = "com.lexi.yaver"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lexi.yaver"
        minSdk = 31
        targetSdk = 35
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
        // Yalnız 64 bit ARM (S26 Ultra): diğer işlemci türlerinin yerel kütüphaneleri APK'ya girmez
        ndk { abiFilters += "arm64-v8a" }
    }

    // Güncellemenin üzerine kurulabilmesi için her sürüm aynı anahtarla imzalanmalı.
    // Anahtar GitHub'da secret'tan gelir; yoksa (yerel derleme) debug anahtarı kullanılır.
    val keystorePath = System.getenv("YAVER_KEYSTORE_PATH")
    signingConfigs {
        if (keystorePath != null) {
            create("yaver") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("YAVER_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("YAVER_KEY_ALIAS")
                keyPassword = System.getenv("YAVER_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("yaver") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions { unitTests.isReturnDefaultValues = true }
    packaging {
        // sherpa-onnx'in C ve C++ arayüzleri kullanılmıyor (yalnız JNI gerekir)
        jniLibs.excludes += setOf("**/libsherpa-onnx-c-api.so", "**/libsherpa-onnx-cxx-api.so")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("com.github.k2-fsa:sherpa-onnx:v1.12.23")      // Piper Türkçe sesleri (telefonda sesli okuma)
    implementation("org.apache.commons:commons-compress:1.27.1")  // indirilen ses arşivini (.tar.bz2) açmak
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // birim testlerinde gerçek JSON ayrıştırma
}
