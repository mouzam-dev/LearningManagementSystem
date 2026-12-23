plugins { id("daura.feature") }

dependencies {
    implementation(project(":core:audio"))
    implementation(libs.play.location)
    implementation(libs.coroutines.play)
    implementation(libs.work)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)
    testImplementation(libs.datastore)
    testImplementation(libs.room.runtime)
    testImplementation(libs.okhttp)
    debugImplementation(libs.compose.test.manifest)
}
