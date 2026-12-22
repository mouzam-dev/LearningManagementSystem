// A library module with Compose screens or components.
plugins {
    id("daura.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")
fun lib(name: String) = libs.findLibrary(name).get()

android.buildFeatures.compose = true

dependencies {
    "implementation"(platform(lib("compose-bom")))
    "androidTestImplementation"(platform(lib("compose-bom")))
    "implementation"(lib("compose-ui"))
    "implementation"(lib("compose-foundation"))
    "implementation"(lib("compose-material3"))
    "implementation"(lib("compose-icons"))
    "implementation"(lib("compose-tooling-preview"))
    "debugImplementation"(lib("compose-tooling"))
    "implementation"(lib("activity-compose"))
    "implementation"(lib("lifecycle-compose"))
    "implementation"(lib("lifecycle-viewmodel-compose"))
    "implementation"(lib("navigation-compose"))
    "implementation"(lib("hilt-navigation"))
}
