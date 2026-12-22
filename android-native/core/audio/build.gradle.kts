plugins { id("daura.library") }

dependencies {
    implementation(project(":core:data"))
    implementation(project(":core:content"))
    api(libs.media3.exoplayer)
    api(libs.media3.session)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.work)
    implementation(libs.hilt.work)
    ksp(libs.hiltx.compiler)
    testImplementation(libs.datastore)
    testImplementation(libs.room.runtime)
    testImplementation(libs.okhttp)
}
