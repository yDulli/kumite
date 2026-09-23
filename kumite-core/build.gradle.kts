plugins {
    id("kumite.java-conventions")
}

description = "Platform-independent core logic of Kumite. Must never depend on Bukkit/Paper."

dependencies {
    // Only used to verify that merged YAML is still valid and semantically correct.
    testImplementation(libs.snakeyaml)
}
