plugins {
    id("base-conventions")
}

// `gradlew :tools:npc-editor:runEditor` starts the NPC editor at http://localhost:8096.
tasks.register<JavaExec>("runEditor") {
    group = "tools"
    description = "Runs the NPC editor."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.NpcEditorKt")
    workingDir = rootProject.projectDir
}

dependencies {
    implementation(projects.orCache)
    implementation(projects.tools.itemDesigner)
    implementation(libs.or2.all.cache)
    implementation(libs.netty.buffer)
    implementation("com.fasterxml.jackson.core:jackson-databind:2.17.2")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.17.2")
}

// `gradlew :tools:npc-editor:raidModels` regenerates the Sanctum raid's architecture models.
tasks.register<JavaExec>("raidModels") {
    group = "tools"
    description = "Generates the Sanctum raid's wall, door, column and floor models."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.raid.RaidModelsKt")
    workingDir = rootProject.projectDir
    args = listOf("content/bosses/dezion/pack/src/main/resources/pack/models")
}

// `gradlew :tools:npc-editor:deathplateModels` regenerates the Deathplate set and Weapon XX models.
tasks.register<JavaExec>("deathplateModels") {
    group = "tools"
    description = "Generates the Deathplate armour and Weapon XX worn/inventory models."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.raid.DeathplateModelsKt")
    workingDir = rootProject.projectDir
    args = listOf(".data/cache/LIVE", "content/bosses/dezion/pack/src/main/resources/pack/models")
}

// `gradlew :tools:npc-editor:dezionLook` dresses Dezion in the Deathplate set and Weapon XX.
tasks.register<JavaExec>("dezionLook") {
    group = "tools"
    description = "Bakes Dezion's look wearing the Deathplate set and Weapon XX."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.raid.DezionLookKt")
    workingDir = rootProject.projectDir
    args = listOf(".data/cache/LIVE")
}

// `gradlew :tools:npc-editor:itemCheck -Pids="1 2"` prints item definitions from the built caches.
tasks.register<JavaExec>("itemCheck") {
    group = "tools"
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.raid.ItemCheckKt")
    workingDir = rootProject.projectDir
    args = listOf(project.findProperty("cache")?.toString() ?: ".data/cache/LIVE") + (project.findProperty("ids")?.toString() ?: "").split(" ").filter { it.isNotBlank() }
}

// `gradlew :tools:npc-editor:amphitheatreSinger` bakes Tempestus's stage singer (preview folder by
// default; pass -PsingerOut=<dir> to write it into a pack).
tasks.register<JavaExec>("amphitheatreSinger") {
    group = "tools"
    description = "Bakes the Tempestus amphitheatre singer."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.raid.AmphitheatreSinger")
    workingDir = rootProject.projectDir
    args = listOf(".data/cache/LIVE", (project.findProperty("singerOut") as String?) ?: ".data/npc-editor-preview")
}

// `gradlew :tools:npc-editor:bikiniWoman` bakes a preview-only caged woman look into
// .data/npc-editor-preview (not packed: open it in the boss preview with ?file=caged_woman_bikini).
tasks.register<JavaExec>("bikiniWoman") {
    group = "tools"
    description = "Bakes a preview-only caged woman look for the boss preview."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.raid.BikiniWoman")
    workingDir = rootProject.projectDir
    args = listOf(".data/cache/LIVE")
}

// `gradlew :tools:npc-editor:cagedFolk` bakes the home city's caged man and woman.
tasks.register<JavaExec>("cagedFolk") {
    group = "tools"
    description = "Bakes the caged man and woman beside the home city's portal."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.raid.CagedFolkKt")
    workingDir = rootProject.projectDir
    args = listOf(".data/cache/LIVE")
}

// `gradlew :tools:npc-editor:cloudTitan` bakes the Cloud Titan on the human skeleton.
tasks.register<JavaExec>("cloudTitan") {
    group = "tools"
    description = "Bakes the Cloud Titan (Obor's body, the museum armour, a boulder club) on the human skeleton."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.npceditor.raid.CloudTitanKt")
    workingDir = rootProject.projectDir
    args = listOf(".data/cache/LIVE")
}
