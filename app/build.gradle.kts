plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.chris.kitchentv"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.chris.kitchentv"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        val url = (project.findProperty("kioskUrl") as String?) ?: "http://homeassistant.local:8123/local/kitchen-kiosk.html?tv=1"
        buildConfigField("String", "DEFAULT_URL", "\"$url\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation("androidx.appcompat:appcompat:1.7.0") }
