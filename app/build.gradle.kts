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
        versionCode = 5
        versionName = "1.4"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("org.mozilla:rhino:1.7.15")
    implementation("com.googlecode.plist:dd-plist:1.30")
    testImplementation("junit:junit:4.13.2")
}
