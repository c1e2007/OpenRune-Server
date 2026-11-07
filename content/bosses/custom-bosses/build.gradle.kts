plugins {
    id("base-conventions")
}

dependencies {
    implementation(projects.api.bosses)
    implementation(projects.content.interfaces.prayerTab)
    implementation(projects.api.death)
    implementation(projects.api.script)
    implementation(projects.api.combat.combatCommons)
    implementation(projects.api.npc)
    implementation(projects.api.player)
    implementation(projects.engine.game)
    implementation(projects.engine.map)
    implementation(projects.api.account)
    implementation(projects.api.net)
    implementation(projects.api.registry)
    implementation(projects.api.pluginCommons)
    implementation(projects.api.repo)
    implementation(libs.jackson.dataformat.toml)
    implementation(libs.jackson.module.kotlin)
}
