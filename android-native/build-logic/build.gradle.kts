plugins { `kotlin-dsl` }

dependencies {
    implementation(libs.agp)
    implementation(libs.kotlin.gradle)
    implementation(libs.compose.gradle)
    implementation(libs.serialization.gradle)
    implementation(libs.ksp.gradle)
    implementation(libs.hilt.gradle)
}
