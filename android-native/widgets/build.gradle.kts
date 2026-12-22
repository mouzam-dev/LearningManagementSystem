plugins { id("daura.compose") }

dependencies {
    implementation(project(":core:design"))
    implementation(project(":core:data"))
    implementation(project(":core:content"))
    implementation(project(":core:audio"))
    implementation(project(":feature:prayer"))
    implementation(libs.glance)
    implementation(libs.glance.material3)
    implementation(libs.work)
    testImplementation(libs.datastore)
    testImplementation(libs.room.runtime)
}
