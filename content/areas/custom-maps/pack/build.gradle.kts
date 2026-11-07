plugins {
    id("base-conventions")
}

dependencies {
    implementation(libs.or2.tools)
}

// Map editor round trip (see README.md in this folder):
//   gradlew :content:areas:custom-maps:custom-maps-pack:syncMapEditor   refresh the editor's working cache
//   gradlew :content:areas:custom-maps:custom-maps-pack:exportMaps      copy edited squares into this pack
val mapTool = "org.rsmod.content.areas.custommaps.pack.CustomMapsToolKt"
val liveCache = rootProject.file(".data/cache/LIVE").path
val editorCache = rootProject.file(".data/map-editor/cache").path
val mapsDir = file("src/main/resources/pack/maps").path

tasks.register<JavaExec>("exportMaps") {
    group = "maps"
    description = "Copies map squares changed in the editor's working cache into this pack."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set(mapTool)
    args = listOf("export", liveCache, editorCache, mapsDir)
}

tasks.register<JavaExec>("syncMapEditor") {
    group = "maps"
    description = "Refreshes the editor's working cache from the current client cache."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set(mapTool)
    args = listOf("sync", liveCache, editorCache, mapsDir)
}
