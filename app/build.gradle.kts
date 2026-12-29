plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "dev.ngoloc.blueremote"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.ngoloc.blueremote"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toInt() ?: 1
        versionName = "0.12"
    }
    signingConfigs {
        create("dev") {
            storeFile = file(System.getenv("SIGNING_STORE") ?: "dev.jks")
            storePassword = System.getenv("SIGNING_PASSWORD")
            keyAlias = "dev"
            keyPassword = System.getenv("SIGNING_PASSWORD")
        }
    }
    buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("dev") } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isIncludeAndroidResources = true }
    buildFeatures { buildConfig = true }
}
dependencies {
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.core:core:1.15.0") // FileProvider for in-app update install
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}
