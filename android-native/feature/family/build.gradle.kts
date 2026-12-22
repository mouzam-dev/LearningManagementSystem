plugins { id("daura.feature") }

/** Optional: without all four, push is off and the app syncs when it is opened and now and then in the background. */
fun firebase(name: String) = providers.gradleProperty("daura.firebase.$name").getOrElse("")

android {
    buildFeatures.buildConfig = true
    defaultConfig {
        buildConfigField("String", "FIREBASE_PROJECT", "\"${firebase("projectId")}\"")
        buildConfigField("String", "FIREBASE_APP", "\"${firebase("applicationId")}\"")
        buildConfigField("String", "FIREBASE_KEY", "\"${firebase("apiKey")}\"")
        buildConfigField("String", "FIREBASE_SENDER", "\"${firebase("senderId")}\"")
    }
}

dependencies {
    implementation(libs.biometric)
    implementation(libs.fragment)
    implementation(libs.credentials)
    implementation(libs.credentials.play)
    implementation(libs.googleid)
    implementation(libs.zxing)
    implementation(libs.barcode)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.compose)
    implementation(libs.media3.transformer)
    implementation(libs.media3.effect)
    implementation(libs.work)
    implementation(libs.hilt.work)
    ksp(libs.hiltx.compiler)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.messaging)
    implementation(libs.coroutines.play)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.test.junit4)
    testImplementation(libs.datastore)
    debugImplementation(libs.compose.test.manifest)
}
