plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.example.vpnapp"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.example.vpnapp"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions {
        jvmTarget = "11"
    }
    
    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.androidx.activity)
    implementation(libs.androidx.constraintlayout)
    
    // OpenVPN Library - Optional (using reflection-based wrapper)
    // Uncomment and configure if you have the library available:
    // implementation("de.blinkt:openvpn:0.7.22") {
    //     exclude(group = "org.bouncycastle")
    // }
    // Or use from GitHub:
    // implementation("com.github.schwabe:ics-openvpn:0.7.22")
    // 
    // Note: The app uses reflection to access OpenVPN classes,
    // so it will work even without this dependency at compile time.
    // You can add the library later if needed.
    
    // Lifecycle components
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    
    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    
    // Preferences
    implementation("androidx.preference:preference-ktx:1.2.1")
    
    // CardView
    implementation("androidx.cardview:cardview:1.0.0")
    
    // Proxy Support Libraries
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.squareup.okhttp3:okhttp-urlconnection:4.12.0")
    
    // SOCKS Proxy Support - Removed (not needed, using OkHttp for proxy)
    // implementation("com.github.marschall:threeten-extra:1.6.0")
    
    // Network and Socket Libraries
    implementation("org.apache.commons:commons-lang3:3.14.0")
    
    // WorkManager for background proxy processing
    implementation("androidx.work:work-runtime-ktx:2.9.0")


    // Sdp pixel library
    implementation("com.intuit.sdp:sdp-android:1.1.1")
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}