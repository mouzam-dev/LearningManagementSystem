// A feature module: Compose, with the design, data and content of the app.
plugins { id("daura.compose") }

dependencies {
    "implementation"(project(":core:design"))
    "implementation"(project(":core:data"))
    "implementation"(project(":core:content"))
}
