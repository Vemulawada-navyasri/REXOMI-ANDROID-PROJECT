import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The TMDB key is read at build time and compiled into the APK, so end users never type one.
// Lookup order: local.properties, -PTMDB_API_KEY=..., environment variable.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val tmdbKey: String = (localProps.getProperty("TMDB_API_KEY")
    ?: providers.gradleProperty("TMDB_API_KEY").orNull
    ?: System.getenv("TMDB_API_KEY")
    ?: "").trim()

if (tmdbKey.isEmpty()) logger.warn("WARNING: TMDB_API_KEY is not set. The app will build but cannot load titles.")

android {
    namespace = "com.duskreel.tv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.duskreel.tv"
        minSdk = 23
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "TMDB_API_KEY", "\"$tmdbKey\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // The app itself uses only the Android platform APIs and the Kotlin standard library.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
