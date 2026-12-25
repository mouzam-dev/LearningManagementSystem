plugins { id("daura.feature") }

dependencies {
    implementation(project(":core:audio"))
    implementation(project(":recite-model"))
    implementation(libs.media3.session)
    implementation(libs.work)
    implementation(libs.hilt.work)
    implementation(libs.okhttp)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)
    testImplementation(libs.datastore)
    testImplementation(libs.room.runtime)
    debugImplementation(libs.compose.test.manifest)
}
