plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.elxecutor.roomify.pilot"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.elxecutor.roomify.pilot"
        minSdk = 31
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
    flavorDimensions += "role"
    productFlavors {
        create("student") {
            dimension = "role"
            applicationIdSuffix = ".student"
            resValue("string", "app_name", "Roomify Student")
            buildConfigField("boolean", "IS_LECTURER", "false")
        }
        create("lecturer") {
            dimension = "role"
            applicationIdSuffix = ".lecturer"
            resValue("string", "app_name", "Roomify Lecturer")
            buildConfigField("boolean", "IS_LECTURER", "true")
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies { testImplementation("junit:junit:4.13.2") }
