plugins {
    id("base-conventions")
    id("game-cache-test-conventions")
}

// `gradlew :tools:item-designer:runDesigner` starts the designer at http://localhost:8095.
// (Not the `application` plugin: its `run` task would also fire on a plain `gradlew run`.)
tasks.register<JavaExec>("runDesigner") {
    group = "tools"
    description = "Runs the item designer."
    classpath = sourceSets["main"].runtimeClasspath
    mainClass.set("org.rsmod.tools.itemdesigner.MainKt")
    workingDir = rootProject.projectDir
}

dependencies {
    implementation(projects.orCache)
    implementation(libs.or2.all.cache)
    implementation(libs.netty.buffer)
    implementation("com.fasterxml.jackson.core:jackson-databind:2.17.2")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.17.2")
}
