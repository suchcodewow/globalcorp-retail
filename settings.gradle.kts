plugins {
    // Downloads JDK 21 if the machine running Gradle doesn't have it (e.g. a build VM with another JDK).
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "globalcorp-retail"
