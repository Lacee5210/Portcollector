plugins {
    id("com.android.application")
}
android {
    namespace = "hu.oasys.deviceport"
    compileSdk = 35
    defaultConfig {
        applicationId = "hu.oasys.deviceport"
        minSdk = 23
        targetSdk = 35
        versionCode = 10
        versionName = "0.3.4"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
