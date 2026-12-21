plugins {
    id("com.android.library")
    id("com.chaquo.python")
}

android {
    namespace = "com.rescuelink.core"
    compileSdk = 37
    defaultConfig {
        minSdk = 24
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    androidResources { noCompress += listOf("onnx", "lm") }
}

chaquopy {
    defaultConfig {
        version = "3.11"
        extractPackages("rescuelink_data", "myanmartools")
    }
}

dependencies {
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
}
