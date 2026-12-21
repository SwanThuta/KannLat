plugins { id("com.android.application") }

android {
    namespace = "com.rescuelink.demo"
    compileSdk = 37
    defaultConfig {
        applicationId = "com.rescuelink.demo"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies { implementation(project(":rescuelink-core")) }
