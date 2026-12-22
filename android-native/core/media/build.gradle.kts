// The camera, the videos and reports made of lessons, and playing a lesson back.
plugins { id("daura.compose") }

dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:data"))
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.compose)
    implementation(libs.media3.exoplayer)
}
