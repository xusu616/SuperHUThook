plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "dev.xvsu.hutwatch"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.xvsu.hutwatch"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
        resValue("string", "app_name", rootProject.name)
        buildConfigField("String", "MODULE_NAME", "\"${rootProject.name}\"")
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    compileOnly("de.robv.android.xposed:api:82")
    implementation("androidx.webkit:webkit:1.12.1")
    testImplementation("junit:junit:4.13.2")
}
