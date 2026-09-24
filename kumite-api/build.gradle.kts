plugins {
    id("kumite.java-conventions")
}

description = "Public API of Kumite for other plugins."

dependencies {
    // Events extend Bukkit's event classes; the server provides them at runtime.
    compileOnly(libs.paper.api)
}

java {
    withSourcesJar()
    withJavadocJar()
}
