plugins { id("daura.library") }

val family = providers.gradleProperty("daura.familyApiUrl")
val google = providers.gradleProperty("daura.googleWebClientId")
val versionName = providers.gradleProperty("daura.versionName")
val versionCode = providers.gradleProperty("daura.versionCode")

android {
    buildFeatures.buildConfig = true
    defaultConfig {
        buildConfigField("String", "FAMILY_API_URL", "\"${family.get()}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${google.get()}\"")
        buildConfigField("String", "VERSION_NAME", "\"${versionName.get()}\"")
        buildConfigField("int", "VERSION_CODE", versionCode.get())
    }
}

ksp { arg("room.schemaLocation", "$projectDir/schemas") }

dependencies {
    api(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    api(libs.okhttp)
    api(libs.serialization.json)
    testImplementation(libs.okhttp.mockwebserver)
}
