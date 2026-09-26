rootProject.name = "kumite"

pluginManagement {
    includeBuild("build-logic")
    repositories {
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/") {
            name = "papermc"
            content {
                includeGroupAndSubgroups("io.papermc")
                includeGroup("com.mojang")
                includeGroup("net.md-5")
            }
        }
        maven("https://repo.extendedclip.com/releases/") {
            name = "placeholderapi"
            content {
                includeGroup("me.clip")
            }
        }
        // Node.js for the frontend build (kumite-web); the node-gradle plugin must not add its own repository.
        ivy("https://nodejs.org/dist/") {
            name = "nodejs"
            patternLayout {
                artifact("v[revision]/[artifact](-v[revision]-[classifier]).[ext]")
            }
            metadataSources {
                artifact()
            }
            content {
                includeModule("org.nodejs", "node")
            }
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

include("kumite-api", "kumite-core", "kumite-paper", "kumite-web")
