plugins { id("daura.feature") }

dependencies {
    implementation(project(":core:audio"))
    implementation(project(":core:media"))
    implementation(project(":recite-model"))
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)
    testImplementation(libs.datastore)
    testImplementation(libs.room.runtime)
    testImplementation(libs.okhttp)
    debugImplementation(libs.compose.test.manifest)
}
