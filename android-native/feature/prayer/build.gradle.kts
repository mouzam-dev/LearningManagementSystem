plugins { id("daura.feature") }

dependencies {
    implementation(libs.play.location)
    implementation(libs.coroutines.play)
    implementation(libs.work)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)
    testImplementation(libs.datastore)
    debugImplementation(libs.compose.test.manifest)
}
