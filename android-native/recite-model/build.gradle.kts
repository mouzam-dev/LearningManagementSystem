// Runs the speech model on the phone, and downloads it.
plugins { id("daura.library") }

android.defaultConfig.consumerProguardFiles("consumer-rules.pro")

dependencies {
    api(project(":recite-engine"))
    implementation(project(":core:data"))
    implementation(project(":core:content"))
    implementation(libs.onnxruntime)
    implementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
    // The same runtime for the computer, so that tests can run the real model.
    testRuntimeOnly(libs.onnxruntime.jvm)
}

tasks.withType<Test>().configureEach {
    maxHeapSize = "2g"
    for (name in listOf("RECITE_MODEL", "RECITE_CLIPS", "TALK_CLIPS")) inputs.property(name, providers.environmentVariable(name).orElse(""))
}
