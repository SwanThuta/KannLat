plugins {
    id("com.android.application")
    id("com.google.gms.google-services")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.rescuelink.demo"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.kannlat.app"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "false")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        debug {
            if (providers.gradleProperty("kannlatEmulators").orNull == "true") {
                buildConfigField("boolean", "USE_FIREBASE_EMULATORS", "true")
            }
        }
    }
    if (providers.gradleProperty("kannlatEmulators").orNull == "true") {
        sourceSets.getByName("debug").manifest.srcFile("src/emulatorDebug/AndroidManifest.xml")
    }
}

dependencies {
    implementation(project(":rescuelink-core"))
    implementation(platform("com.google.firebase:firebase-bom:34.12.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.work:work-runtime-ktx:2.10.4")
    testImplementation("junit:junit:4.13.2")
}
