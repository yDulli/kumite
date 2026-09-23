import xyz.jpenilla.runpaper.task.RunServer

plugins {
    id("kumite.java-conventions")
    alias(libs.plugins.shadow)
    alias(libs.plugins.run.paper)
}

description = "The Kumite Paper plugin."

dependencies {
    implementation(project(":kumite-api"))
    implementation(project(":kumite-core"))

    compileOnly(libs.paper.api)
    // Loaded at runtime through the `libraries:` section of plugin.yml, never shaded.
    compileOnly(libs.hikari)

    testImplementation(libs.paper.api)
    testImplementation(libs.hikari)
    testImplementation(libs.bundles.jdbc.drivers)
    testImplementation(libs.testcontainers.junit)
    testImplementation(libs.testcontainers.mysql)
    testImplementation(libs.testcontainers.mariadb)
}

val gitCommit = providers.exec {
    commandLine("git", "rev-parse", "--short=10", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim().ifEmpty { "unknown" } }

tasks.processResources {
    val props = mapOf(
        "version" to project.version.toString(),
        "commit" to gitCommit.get(),
        "paperApi" to libs.versions.paper.api.get(),
        "libHikari" to libs.hikari.get().toString(),
        "libSqlite" to libs.sqlite.jdbc.get().toString(),
        "libMysql" to libs.mysql.connector.get().toString(),
        "libMariadb" to libs.mariadb.connector.get().toString(),
    )
    inputs.properties(props)
    filesMatching(listOf("plugin.yml", "kumite-build.properties")) {
        expand(props)
    }
}

// The shadow jar is the one and only plugin jar.
tasks.jar {
    enabled = false
}

tasks.shadowJar {
    archiveBaseName = "Kumite"
    archiveClassifier = ""
    // Kumite uses no server internals: tells Paper 1.21.x not to remap the jar on first load.
    manifest {
        attributes("paperweight-mappings-namespace" to "mojang")
    }
    // Nothing third-party is shaded yet. Every shaded dependency MUST be relocated below gg.kumite.libs, e.g.
    // relocate("com.example.lib", "gg.kumite.libs.lib") – verifyPluginJar fails the build otherwise.
}

val verifyPluginJar = tasks.register<VerifyPluginJar>("verifyPluginJar") {
    description = "Checks that the plugin jar only contains relocated classes."
    group = "verification"
    pluginJar = tasks.shadowJar.flatMap { it.archiveFile }
    allowedPackage = "gg.kumite"
    report = layout.buildDirectory.file("reports/verifyPluginJar.txt")
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

tasks.check {
    dependsOn(verifyPluginJar)
}

// Local test servers only. The EULA flag accepts the Minecraft EULA (https://aka.ms/MinecraftEULA) for these servers.
val testServerJvmArgs = listOf("-Xms1G", "-Xmx2G", "-Dcom.mojang.eula.agree=true", "-Dfile.encoding=UTF-8")

tasks.runServer {
    minecraftVersion(libs.versions.paper.min.get())
    runDirectory = rootProject.layout.projectDirectory.dir("run")
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(21) }
    jvmArgs(testServerJvmArgs)
}

tasks.register<RunServer>("runServerLatest") {
    description = "Runs a local Paper test server on the newest supported version."
    group = "run paper"
    minecraftVersion(libs.versions.paper.latest.get())
    runDirectory = rootProject.layout.projectDirectory.dir("run-latest")
    pluginJars(tasks.shadowJar.flatMap { it.archiveFile })
    javaLauncher = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(25) }
    jvmArgs(testServerJvmArgs)
}
