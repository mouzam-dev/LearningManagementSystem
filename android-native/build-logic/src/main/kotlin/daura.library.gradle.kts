// Every Android library module: SDK levels, Java level, Hilt, serialization, coroutines and unit tests.
plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
    id("com.google.dagger.hilt.android")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
fun lib(name: String) = libs.findLibrary(name).get()

android {
    namespace = "com.mujassir.daura" + path.replace(':', '.').replace("-", "")
    compileSdk { version = release(37) }
    defaultConfig {
        minSdk { version = release(29) }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    testOptions.unitTests.isIncludeAndroidResources = true
}

// Tests can use the resources, and that alone counts as a test source: a module without tests is no fault.
tasks.withType<Test>().configureEach { failOnNoDiscoveredTests = false }

// Unit tests run on the computer, which needs the SQLite made for it.
configurations.matching { it.name.endsWith("UnitTestRuntimeClasspath") }.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("androidx.sqlite:sqlite-bundled-android")).using(module("androidx.sqlite:sqlite-bundled-jvm:${libs.findVersion("sqlite").get().requiredVersion}"))
    }
}

dependencies {
    "implementation"(lib("core-ktx"))
    "implementation"(lib("coroutines-android"))
    "implementation"(lib("serialization-json"))
    "implementation"(lib("hilt-android"))
    "ksp"(lib("hilt-compiler"))
    "testImplementation"(lib("junit"))
    "testImplementation"(lib("coroutines-test"))
    "testImplementation"(lib("robolectric"))
    "testImplementation"(lib("test-core"))
    "androidTestImplementation"(lib("androidx-junit"))
    "androidTestImplementation"(lib("test-runner"))
}
