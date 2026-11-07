plugins {
    id("base-conventions")
}

dependencies {
    implementation(libs.or2.tools)
    implementation(libs.jackson.dataformat.toml)
    implementation(libs.jackson.module.kotlin)
}

// Boss creator (see ../README.md):
//   gradlew :content:bosses:custom-bosses:custom-bosses-pack:createBosses
// reads every boss file in ../src/main/resources/custom-bosses and writes the npc configs, ids,
// drop tables and spawns the cache build and the server need.
val bossesModule = projectDir.parentFile

tasks.register<JavaExec>("createBosses") {
    group = "bosses"
    description = "Generates npc configs, gamevals, drop tables and spawns for the custom bosses."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.content.bosses.custombosses.pack.BossCreatorToolKt")
    args =
        listOf(
            File(bossesModule, "src/main/resources/custom-bosses").path,
            projectDir.path,
            File(bossesModule, "src/main/resources/drops/tables/custom-bosses").path,
            rootProject.file(".data/raw-cache/map/npcs/custom_bosses.toml").path,
        )
}
