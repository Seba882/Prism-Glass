import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// Release signing: key.properties (local, git-ignored) or PRISM_* environment variables (CI secrets).
// Without them release builds stay unsigned. The keystore itself is never stored in the repository.
val signingProps = Properties().apply {
    rootProject.file("key.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}
fun signingValue(property: String, env: String): String? = signingProps.getProperty(property) ?: System.getenv(env)
val releaseStore = signingValue("storeFile", "PRISM_KEYSTORE")

android {
    namespace = "com.prismglass.launcher"
    compileSdk = 37
    ndkVersion = "28.2.13676358"
    externalNativeBuild.cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
    }
    defaultConfig {
        applicationId = "com.prismglass.launcher"
        minSdk = 31
        targetSdk = 37
        versionCode = 92
        versionName = "0.22.56"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    sourceSets.getByName("androidTest").assets.directories.add("$projectDir/schemas")
    buildFeatures { compose = true; buildConfig = true }
    flavorDimensions += "distribution"
    productFlavors {
        create("standard") {
            dimension = "distribution"
            buildConfigField("boolean", "DISCOVER_AVAILABLE", "true")
        }
        create("fdroid") {
            dimension = "distribution"
            buildConfigField("boolean", "DISCOVER_AVAILABLE", "false")
        }
    }
    signingConfigs {
        if (releaseStore != null) create("release") {
            storeFile = file(releaseStore)
            storePassword = signingValue("storePassword", "PRISM_KEYSTORE_PASSWORD")
            keyAlias = signingValue("keyAlias", "PRISM_KEY_ALIAS")
            keyPassword = signingValue("keyPassword", "PRISM_KEY_PASSWORD")
        }
    }
    buildTypes {
        getByName("release") {
            if (releaseStore != null) signingConfig = signingConfigs.getByName("release")
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { animationsDisabled = true }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("com.google.ai.edge.litert:litert:1.4.1")
    implementation("androidx.datastore:datastore-preferences:1.3.0")
    implementation("androidx.room:room-runtime:2.8.5")
    implementation("androidx.room:room-ktx:2.8.5")
    ksp("androidx.room:room-compiler:2.8.5")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM unit tests (the Android stub throws "not mocked").
    testImplementation("org.json:json:20240303")
    androidTestImplementation(platform("androidx.compose:compose-bom:2026.09.00"))
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    // Compose UI tests otherwise pull an older Espresso with removed platform reflection.
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}





