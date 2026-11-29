plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

group = "com.globalcorp"
version = "1.0.0"

repositories {
    mavenCentral()
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        allWarningsAsErrors = true
    }
}

application {
    mainClass = "com.globalcorp.retail.ApplicationKt"
}

dependencies {
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.postgresql)
    implementation(libs.hikari)
    runtimeOnly(libs.logback)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.ktor.server.test.host)
    testRuntimeOnly(libs.junit.launcher)
}

testing {
    suites {
        // PostgreSQL tests (Testcontainers, needs Docker). Kept out of `test` so Harness Test
        // Intelligence selects only fast, database-free tests.
        register<JvmTestSuite>("integrationTest") {
            useJUnitJupiter(libs.versions.junit)
            dependencies {
                implementation(project())
                implementation(libs.ktor.server.test.host)
                implementation(libs.ktor.serialization.json)
                implementation(libs.hikari)
                implementation(libs.postgresql)
                implementation(libs.kotlin.test)
                implementation(libs.testcontainers.postgresql)
                implementation(libs.testcontainers.junit)
            }
            targets.all {
                testTask.configure {
                    shouldRunAfter(tasks.test)
                    // Colima (this repo's local Docker on macOS) isn't found automatically.
                    val colima = File(System.getProperty("user.home"), ".colima/default/docker.sock")
                    if (System.getenv("DOCKER_HOST") == null && colima.exists()) {
                        environment("DOCKER_HOST", "unix://${colima.path}")
                        environment("TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE", "/var/run/docker.sock")
                    }
                }
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
    // Harness Test Intelligence (Run Tests step, v1) passes its agent this way. A no-op elsewhere.
    System.getProperty("HARNESS_JAVA_AGENT")?.let { jvmArgs(it) }
    // TI runs a filtered subset of tests; an empty selection must not fail the build.
    filter { isFailOnNoMatchingTests = false }
}

tasks.named("check") {
    dependsOn(testing.suites.named("integrationTest"))
}
