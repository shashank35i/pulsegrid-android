plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.gms.google-services")
}

android {
    namespace = "com.pulsegrid.app"
    compileSdk = 35

    fun prop(name: String): String =
        (project.findProperty(name) as String?)?.trim().orEmpty()

    defaultConfig {
        applicationId = "com.pulsegrid.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // BuildConfig fields (Kotlin DSL format)
        buildConfigField("String", "GEMINI_API_KEY", "\"${prop("GEMINI_API_KEY")}\"")

        buildConfigField("String", "OPENAI_API_KEY", "\"${prop("OPENAI_API_KEY")}\"")
        buildConfigField("String", "OPENAI_API_KEY_1", "\"${prop("OPENAI_API_KEY_1")}\"")
        buildConfigField("String", "OPENAI_API_KEY_2", "\"${prop("OPENAI_API_KEY_2")}\"")
        buildConfigField("String", "OPENAI_API_KEY_3", "\"${prop("OPENAI_API_KEY_3")}\"")
        buildConfigField("String", "OPENAI_API_KEY_4", "\"${prop("OPENAI_API_KEY_4")}\"")
        buildConfigField("String", "OPENAI_API_KEY_5", "\"${prop("OPENAI_API_KEY_5")}\"")
    }

    buildFeatures {
        buildConfig = true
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

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("com.airbnb.android:lottie:6.3.0")

    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.viewpager2:viewpager2:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.4")
    implementation("androidx.gridlayout:gridlayout:1.0.0")

    implementation("com.google.code.gson:gson:2.10.1")
    implementation("com.facebook.shimmer:shimmer:0.5.0")
    implementation("com.github.bumptech.glide:glide:4.16.0")

    implementation("com.google.mlkit:translate:17.0.3")
    implementation("org.tensorflow:tensorflow-lite:2.13.0")

    // Firebase BOM
    implementation(platform("com.google.firebase:firebase-bom:33.6.0"))
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-database-ktx")
    implementation("com.google.firebase:firebase-messaging-ktx")
    implementation("com.google.firebase:firebase-functions-ktx")

    // Networking
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // Security / Payments / Work
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("com.razorpay:checkout:1.6.33")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation(libs.firebase.storage)

    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
}
