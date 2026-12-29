plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.gyroslash.mobile"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.gyroslash.mobile"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "2.0.0"
    }

    // Yayın imzası sadece CI'da: anahtar repoda durmaz, workflow ortam değişkeniyle verir.
    // Değişken yoksa release APK imzasız çıkar; günlük geliştirme debug build ile sürer.
    val anahtarDosyasi = System.getenv("ANDROID_KEYSTORE_FILE")
    if (!anahtarDosyasi.isNullOrEmpty()) {
        signingConfigs {
            create("yayin") {
                storeFile = file(anahtarDosyasi)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = "gyroslash"
                keyPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            }
        }
        buildTypes {
            release { signingConfig = signingConfigs.getByName("yayin") }
        }
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    implementation(platform("androidx.compose:compose-bom:2025.10.00"))

    debugImplementation("androidx.compose.ui:ui-tooling")
}
