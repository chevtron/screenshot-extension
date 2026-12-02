plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.example.livestickermaker"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        // IMPORTANT: change this to your own unique ID before publishing,
        // for example "com.yourname.livestickermaker". Google Play won't accept "com.example".
        applicationId = "com.example.livestickermaker"
        minSdk = 28
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        // The address WhatsApp uses to read your sticker packs from this app.
        val stickerAuthority = "$applicationId.stickercontentprovider"
        manifestPlaceholders["stickerAuthority"] = stickerAuthority
        buildConfigField("String", "STICKER_AUTHORITY", "\"$stickerAuthority\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.core:core-ktx:1.19.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.11.0")

    // Ads (Google AdMob) and the consent message for Europe
    implementation("com.google.android.gms:play-services-ads:25.5.0")
    implementation("com.google.android.ump:user-messaging-platform:4.0.0")

    // The one-time "Unlimited" purchase through Google Play
    implementation("com.android.billingclient:billing-ktx:9.1.0")

    // Cuts the subject out of each frame (runs on the phone, free)
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")

    // Reads GIF frames one at a time
    implementation("com.github.bumptech.glide:gifdecoder:5.0.10")

    testImplementation("junit:junit:4.13.2")
}
