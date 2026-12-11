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
        versionCode = 8
        versionName = "0.3.2"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

val encodedLogoFile = layout.projectDirectory.file("portcollector-logo.webp.b64")
val generatedLogoResources = layout.buildDirectory.dir("generated/portcollectorLogo/res")

val decodePortCollectorLogo by tasks.registering {
    inputs.file(encodedLogoFile)
    outputs.dir(generatedLogoResources)
    doLast {
        val encoded = encodedLogoFile.asFile.readText().trim()
        require(encoded.isNotEmpty()) { "PortCollector logo asset is empty." }
        val logoBytes = java.util.Base64.getDecoder().decode(encoded)
        require(
            logoBytes.size >= 12 &&
                String(logoBytes, 0, 4, Charsets.US_ASCII) == "RIFF" &&
                String(logoBytes, 8, 4, Charsets.US_ASCII) == "WEBP"
        ) { "PortCollector logo asset is not a valid WebP file." }

        val outputFile = generatedLogoResources.get()
            .file("drawable-nodpi/portcollector_logo.webp").asFile
        outputFile.parentFile.mkdirs()
        outputFile.writeBytes(logoBytes)
    }
}

android.sourceSets.getByName("main").res.srcDir(generatedLogoResources)
tasks.named("preBuild").configure {
    dependsOn(decodePortCollectorLogo)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
