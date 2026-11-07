plugins {
    id("base-conventions")
}

dependencies {
    implementation(projects.api.market)
    implementation(projects.api.pluginCommons)
    implementation(projects.api.repo)
    implementation(projects.content.interfaces.bank)
    implementation(projects.engine.game)
    implementation(projects.engine.map)
}
