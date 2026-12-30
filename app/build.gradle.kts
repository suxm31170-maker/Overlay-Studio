plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.overlaystudio"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.overlaystudio.preview2"
        minSdk = 26
        targetSdk = 35
        versionCode = 36
        versionName = "1.19.3-hazard-classification-fix"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.mozilla:rhino:1.7.15")
    implementation("com.googlecode.plist:dd-plist:1.30")
    // Bundled local OCR model: works offline without a first-run model download.
    implementation("com.google.mlkit:text-recognition:16.0.1")
    testImplementation("junit:junit:4.13.2")
}
