plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "dev.ngoloc.blueremote"
    compileSdk = 35
    defaultConfig {
        applicationId = "dev.ngoloc.blueremote"
        minSdk = 26
        targetSdk = 35
        versionCode = providers.environmentVariable("GITHUB_RUN_NUMBER").orNull?.toInt() ?: 1
        versionName = "0.2"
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
}
dependencies { testImplementation("junit:junit:4.13.2") }
