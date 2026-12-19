import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Push notifications (Firebase). The config is not in the repo: put google-services.json (with the
// id.arus.app and id.arus.app.dev clients) in app/. Without it the app builds and runs, without push.
if (file("google-services.json").exists()) {
    apply(plugin = libs.plugins.google.services.get().pluginId)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

// Only dev builds may point at another backend (e.g. http://10.0.2.2:8080/ from the emulator).
val devApiBaseUrlOverride: String = localProperties.getProperty("arus.apiBaseUrl", "")

// Google Maps / Places key for Android (address map). Kept out of the repo: set arus.mapsApiKey in
// local.properties or the MAPS_API_KEY environment variable. Without it the map shows an error.
val mapsApiKey: String = localProperties.getProperty("arus.mapsApiKey") ?: System.getenv("MAPS_API_KEY") ?: ""

// Idle logout (web: VITE_IDLE_TIMEOUT / VITE_IDLE_WARNING_TIMEOUT), in ms. Only dev builds may
// shorten it for testing; 0 keeps the default (15 minutes, warning 2 minutes before).
val devIdleTimeoutMs: Long = localProperties.getProperty("arus.idleTimeoutMs")?.toLongOrNull() ?: 0L
val devIdleWarningMs: Long = localProperties.getProperty("arus.idleWarningMs")?.toLongOrNull() ?: 0L

android {
    namespace = "id.arus.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.arus.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resValue("string", "app_name", "Arus")
        manifestPlaceholders["mapsApiKey"] = mapsApiKey
        buildConfigField("String", "MAPS_API_KEY", "\"$mapsApiKey\"")
    }

    flavorDimensions += listOf("env")
    productFlavors {
        create("dev") {
            dimension = "env"
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
            buildConfigField("String", "APP_ENV", "\"dev\"")
            buildConfigField("String", "API_BASE_URL_OVERRIDE", "\"$devApiBaseUrlOverride\"")
            buildConfigField("long", "IDLE_TIMEOUT_MS", "${devIdleTimeoutMs}L")
            buildConfigField("long", "IDLE_WARNING_MS", "${devIdleWarningMs}L")
        }
        create("prod") {
            dimension = "env"
            buildConfigField("String", "APP_ENV", "\"prod\"")
            buildConfigField("String", "API_BASE_URL_OVERRIDE", "\"\"")
            buildConfigField("long", "IDLE_TIMEOUT_MS", "0L")
            buildConfigField("long", "IDLE_WARNING_MS", "0L")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)

    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    // Remote images of the dashboard (feature icons, banners, profile photo).
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)

    // Address map (web: GoogleMapComponent, PlaceAutocomplete, navigator.geolocation).
    implementation(libs.play.services.maps)
    implementation(libs.maps.compose)
    implementation(libs.play.services.location)
    implementation(libs.places)
    implementation(libs.kotlinx.coroutines.play.services)

    // Push notifications (web: src/helpers/firebase.ts); active only with google-services.json.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.androidx.lifecycle.process)

    // Saridana pages (web: SaridanaIframeModal) in a WebView, with a document-start bridge script.
    implementation(libs.androidx.webkit)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
}
