plugins {
    id("kumite.java-conventions")
}

description = "Public API of Kumite for other plugins."

java {
    withSourcesJar()
    withJavadocJar()
}
