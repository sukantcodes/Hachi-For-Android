plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.sukantcodes.hachiandroid"
    compileSdk = 34

    defaultConfig {
        applicationId = "io.github.sukantcodes.hachiandroid"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.0.1"
    }
    sourceSets["main"].java.srcDir("src/main/kotlin")
    sourceSets["test"].java.srcDir("src/test/kotlin")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// Shared bridge contract (also run by the Python suite) is read from ../../contract.
tasks.withType<Test>().configureEach {
    systemProperty("contract.dir", rootProject.projectDir.parentFile.resolve("contract").absolutePath)
}
