import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Signing data never lives in the repository. It comes from keystore.properties
// (path in env JD_SIGNING_PROPERTIES or ./keystore.properties) or from env vars in CI.
val signing = Properties().apply {
    val f = file(System.getenv("JD_SIGNING_PROPERTIES") ?: "../keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
    System.getenv("JD_STORE_FILE")?.let { setProperty("storeFile", it) }
    System.getenv("JD_STORE_PASSWORD")?.let { setProperty("storePassword", it) }
    System.getenv("JD_KEY_ALIAS")?.let { setProperty("keyAlias", it) }
    System.getenv("JD_KEY_PASSWORD")?.let { setProperty("keyPassword", it) }
}
val canSign = signing.getProperty("storeFile")?.let { file(it).exists() } == true

android {
    namespace = "app.finpocket"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.finpocket"
        minSdk = 28
        targetSdk = 35
        versionCode = 10
        versionName = "1.3.0"
    }

    androidResources {
        // Only ship German and English strings of the libraries (Material, Media3, AppCompat).
        localeFilters += listOf("de", "en")
    }

    signingConfigs {
        if (canSign) create("release") {
            storeFile = file(signing.getProperty("storeFile"))
            storePassword = signing.getProperty("storePassword")
            keyAlias = signing.getProperty("keyAlias")
            keyPassword = signing.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (canSign) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    buildFeatures { buildConfig = true; viewBinding = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}

tasks.withType<Test>().configureEach {
    systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
    System.getProperty("jd.liveUpdate")?.let { systemProperty("jd.liveUpdate", it) }
    testLogging { showStandardStreams = true }
}
