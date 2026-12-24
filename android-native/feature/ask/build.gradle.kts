plugins { id("daura.feature") }

android {
    buildFeatures.buildConfig = true
    defaultConfig.buildConfigField("String", "ASK_API_URL", "\"${providers.gradleProperty("daura.askApiUrl").get()}\"")
}

dependencies {
    implementation(project(":core:audio"))
    implementation(project(":core:media"))
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)
    testImplementation(libs.datastore)
    testImplementation(libs.room.runtime)
    testImplementation(libs.okhttp.mockwebserver)
    debugImplementation(libs.compose.test.manifest)
}
