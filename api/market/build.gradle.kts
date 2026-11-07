plugins {
    id("base-conventions")
}

kotlin {
    explicitApi()
}

dependencies {
    implementation(libs.guice)
    implementation(libs.kotlin.inline.logger)
    implementation(projects.engine.game)
    implementation(projects.engine.module)
}
