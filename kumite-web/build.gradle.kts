import com.github.gradle.node.npm.task.NpmTask

// The web pages (Vite + React + TypeScript). The build lands in the plugin jar under web/ (see kumite-paper).
plugins {
    base
    alias(libs.plugins.node.gradle)
}

description = "The Kumite web pages: player profiles, match pages and leaderboards."

node {
    version = libs.versions.nodejs.get()
    download = true
    // The repository is declared in settings.gradle.kts (projects may not add their own).
    distBaseUrl = null as String?
    npmInstallCommand = "ci"
}

val buildWeb = tasks.register<NpmTask>("buildWeb") {
    description = "Type-checks and builds the web pages."
    group = "build"
    dependsOn(tasks.npmInstall)
    npmCommand = listOf("run", "build")
    inputs.dir("src")
    inputs.dir("public")
    inputs.files("index.html", "package.json", "package-lock.json", "tsconfig.json", "vite.config.ts")
    outputs.dir(layout.buildDirectory.dir("dist"))
}

tasks.assemble {
    dependsOn(buildWeb)
}

// What kumite-paper packs into the plugin jar.
val webDist = Attribute.of("gg.kumite.web", String::class.java)
configurations.consumable("webDist") {
    attributes {
        attribute(webDist, "dist")
    }
    outgoing.artifact(layout.buildDirectory.dir("dist")) {
        builtBy(buildWeb)
    }
}
