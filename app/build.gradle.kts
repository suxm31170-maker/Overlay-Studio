plugins {
    id("com.android.application")
}

android {
    namespace = "com.example.overlaystudio"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.example.overlaystudio"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.2"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.mozilla:rhino:1.7.15")
    testImplementation("junit:junit:4.13.2")
}
