// Following, judging and comparing recitations. Pure Kotlin, so its tests run on the computer.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
kotlin.compilerOptions.jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21

dependencies {
    implementation(libs.serialization.json)
    testImplementation(libs.junit)
}

tasks.test {
    maxHeapSize = "2g"
    // The sounds files, the made-up recitations of a longer run, and recorded ones that are not in the repository.
    inputs.dir("../../ios/Daura/Resources/recite-sounds").withPathSensitivity(PathSensitivity.RELATIVE)
    for (name in listOf("RECITE_MADE_UP", "RECITE_CLIPS")) inputs.property(name, providers.environmentVariable(name).orElse(""))
}
