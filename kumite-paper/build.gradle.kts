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
    // Optional: placeholders for other plugins, only used when PlaceholderAPI is installed.
    compileOnly(libs.placeholderapi)

    testImplementation(libs.paper.api)
    testImplementation(libs.hikari)
    testImplementation(libs.bundles.jdbc.drivers)
    testImplementation(libs.testcontainers.junit)
    testImplementation(libs.testcontainers.mysql)
    testImplementation(libs.testcontainers.mariadb)
}

// The web pages from kumite-web, packed into the jar under web/.
val webDistAttribute = Attribute.of("gg.kumite.web", String::class.java)
val web = configurations.dependencyScope("web")
val webFiles = configurations.resolvable("webFiles") {
    extendsFrom(web.get())
    attributes {
        attribute(webDistAttribute, "dist")
    }
}
dependencies {
    web(project(":kumite-web"))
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
    from(webFiles) {
        into("web")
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

// Compile the plugin a second time against the newest Paper API. Kumite is built against the oldest supported
// API; this catches API that newer versions removed or changed before a server does.
val latestPaperApiClasspath = configurations.resolvable("latestPaperApiClasspath") {
    extendsFrom(configurations.implementation.get(), configurations.compileOnly.get())
    attributes {
        attribute(Usage.USAGE_ATTRIBUTE, objects.named(Usage.JAVA_API))
        attribute(Category.CATEGORY_ATTRIBUTE, objects.named(Category.LIBRARY))
        attribute(LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE, objects.named(LibraryElements.JAR))
        attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.EXTERNAL))
        attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 25)
    }
    resolutionStrategy.eachDependency {
        if (requested.group == "io.papermc.paper" && requested.name == "paper-api") {
            useVersion(libs.versions.latest.paper.api.get())
            because("compatibility check against the newest Paper API")
        }
    }
}

val compileAgainstLatestPaperApi = tasks.register<JavaCompile>("compileAgainstLatestPaperApi") {
    description = "Compiles the plugin against the newest Paper API to catch removed or changed API."
    group = "verification"
    source = sourceSets.main.get().java
    classpath = latestPaperApiClasspath.get()
    destinationDirectory = layout.buildDirectory.dir("latest-paper-api/classes")
    javaCompiler = javaToolchains.compilerFor { languageVersion = JavaLanguageVersion.of(25) }
    options.encoding = "UTF-8"
    options.release = 25
    // Only API marked for removal is listed; plain deprecations of the newer API are summarized.
    options.compilerArgs = mutableListOf("-Xlint:removal", "-Xlint:-options")
}

tasks.check {
    dependsOn(verifyPluginJar, compileAgainstLatestPaperApi)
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

// Records the current default texts, menus and hotbar as known defaults, so installations that still have an older,
// unchanged value get the new one (see DefaultsHistory). DefaultsHistoryTest fails until this ran after a change.
tasks.register<JavaExec>("updateDefaultsHistory") {
    description = "Adds the current default texts, menus and hotbar to src/main/resources/defaults-history.json."
    group = "kumite"
    classpath = sourceSets.test.get().runtimeClasspath
    mainClass = "gg.kumite.paper.config.DefaultsHistoryUpdater"
    args(file("src/main/resources/defaults-history.json").absolutePath, file("src/main/resources").absolutePath)
}
