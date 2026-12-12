plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.tayebi7.fennecplayer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.tayebi7.fennecplayer"
        minSdk = 21
        targetSdk = 35
        versionCode = 3
        versionName = "1.2"
        // رابط خادم الربط عن بُعد (انشره من مجلد backend). يمكن تعيينه: -PFENNEC_API_BASE_URL=https://...
        val api = (project.findProperty("FENNEC_API_BASE_URL") as String?) ?: System.getenv("FENNEC_API_BASE_URL") ?: "https://xvwrfzyfczwmvjeizioz.supabase.co"
        buildConfigField("String", "FENNEC_API_BASE_URL", "\"$api\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { buildConfig = true }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    // Coroutines (كانت مفقودة وتسبب فشل البناء)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // الاتصال بالسيرفر
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.google.code.gson:gson:2.10.1")

    // مشغل الفيديو (Media3) - وحدة HLS ضرورية لروابط m3u8
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    // تحميل صور الشعارات والبوسترات
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.github.bumptech.glide:glide:4.16.0")
}
