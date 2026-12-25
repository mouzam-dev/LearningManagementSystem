import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.baselineprofile)
}

// The upload key stays outside the repository: keystore.properties has storeFile, storePassword, keyAlias, keyPassword.
val keystore = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { file ->
    Properties().apply { file.inputStream().use(::load) }
}

android {
    namespace = "com.mujassir.daura"
    compileSdk { version = release(37) }
    defaultConfig {
        applicationId = "com.mujassir.daura"
        minSdk { version = release(29) }
        targetSdk { version = release(37) }
        versionName = providers.gradleProperty("daura.versionName").get()
        versionCode = providers.gradleProperty("daura.versionCode").get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += "arm64-v8a" }
    }
    signingConfigs {
        if (keystore != null) create("upload") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Names for native crashes in the Play Console. Needs the NDK; libraries that come stripped have none to give.
            ndk { debugSymbolLevel = "SYMBOL_TABLE" }
            // Without the upload key a release build is signed for testing only.
            signingConfig = signingConfigs.findByName("upload") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures.compose = true
    androidResources.generateLocaleConfig = false
    packaging.resources.excludes += "/META-INF/{AL2.0,LGPL2.1,versions/9/OSGI-INF/MANIFEST.MF}"
}

dependencies {
    listOf(
        ":core:design", ":core:data", ":core:audio", ":core:content", ":core:media", ":recite-model", ":widgets",
        ":feature:today", ":feature:quran", ":feature:qaida", ":feature:practice", ":feature:prayer", ":feature:arabic", ":feature:ask", ":feature:family", ":feature:settings",
    ).forEach { implementation(project(it)) }
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.core.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.activity.compose)
    implementation(libs.fragment)
    implementation(libs.lifecycle.compose)
    implementation(libs.lifecycle.process)
    implementation(libs.navigation.compose)
    implementation(libs.hilt.android)
    implementation(libs.hilt.navigation)
    implementation(libs.hilt.work)
    implementation(libs.work)
    implementation(libs.splashscreen)
    implementation(libs.profileinstaller)
    implementation(libs.serialization.json)
    ksp(libs.hilt.compiler)
    ksp(libs.hiltx.compiler)
    baselineProfile(project(":benchmark"))
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test.junit4)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.test.manifest)
}

// Hilt 2.61 brings a metadata reader that stops at Kotlin 2.4.
configurations.configureEach { resolutionStrategy.force("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}") }
