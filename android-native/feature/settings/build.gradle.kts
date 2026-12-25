plugins { id("daura.feature") }

dependencies {
    implementation(project(":feature:prayer"))
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)
    debugImplementation(libs.compose.test.manifest)
}
