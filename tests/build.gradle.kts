import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.kotlinJvm)
}

repositories {
    mavenCentral()
}

dependencies {
    testImplementation(kotlin("test"))
}

tasks.test {
    useJUnitPlatform()
    maxParallelForks = 1
}

// The tests run against a database started via Docker, which Gradle does not see as an input. A cached result could
// therefore hide a failure, so test results are never taken from the build cache.
allprojects {
    tasks.withType<Test>().configureEach {
        outputs.doNotCacheIf("tests depend on a database outside of Gradle's inputs") { true }
    }
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")

    repositories {
        mavenCentral()
    }
    group = "de.quati.pgen"
    version = System.getenv("GIT_TAG_VERSION") ?: "1.0-SNAPSHOT"

    kotlin {
        jvmToolchain(21)
        compilerOptions {
            allWarningsAsErrors = true
            jvmTarget.set(JvmTarget.JVM_21)
            languageVersion.set(KotlinVersion.KOTLIN_2_2)
            freeCompilerArgs.add("-Xcontext-parameters")
            optIn.add("kotlin.time.ExperimentalTime")
            optIn.add("kotlin.uuid.ExperimentalUuidApi")
        }
    }

    dependencies {
        testImplementation(kotlin("test"))
        testImplementation("io.kotest:kotest-assertions-core:6.2.7")
        testRuntimeOnly("org.slf4j:slf4j-simple:2.0.20")
    }

    tasks.test {
        useJUnitPlatform()
        maxParallelForks = 1
    }
}