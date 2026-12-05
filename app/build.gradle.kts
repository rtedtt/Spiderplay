plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// الـ keystore الدائم موجود في جذر المشروع: spiderplay-release.jks
// نفس الشهادة في كل بناء => التثبيت يتم كتحديث فوق النسخة القديمة بدون حذف البيانات
val keystoreFile = rootProject.file("spiderplay-release.jks")
val ksStorePass = System.getenv("SPIDER_KS_PASS") ?: "SpiderPlay@2026"
val ksKeyPass = System.getenv("SPIDER_KEY_PASS") ?: "SpiderPlay@2026"
val ksAlias = System.getenv("SPIDER_KS_ALIAS") ?: "spiderplay"

android {
    namespace = "com.rtedtt.spiderplay"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.rtedtt.spiderplay"
        minSdk = 26
        targetSdk = 35
        versionCode = 50
        versionName = "5.0"
    }

    signingConfigs {
        create("spiderRelease") {
            storeFile = keystoreFile
            storePassword = ksStorePass
            keyAlias = ksAlias
            keyPassword = ksKeyPass
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("spiderRelease")
        }
        debug {
            // نفس التوقيع حتى لو بنيت debug => يتثبت فوق الإصدار
            signingConfig = signingConfigs.getByName("spiderRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")
implementation("androidx.media3:media3-extractor:1.4.1")
    implementation("com.google.guava:guava:33.2.1-android")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
}
