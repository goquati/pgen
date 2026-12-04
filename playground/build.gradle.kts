import java.net.URI
import java.security.MessageDigest
import java.util.Base64

plugins {
    kotlin("jvm") version "2.4.21"
    id("org.teavm") version "0.17.0"
    application
}

repositories {
    mavenCentral()
}

dependencies {
    implementation("de.quati.pgen:plugin")
    implementation("org.slf4j:slf4j-api:2.0.17")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
    implementation(teavm.libs.jsoApis)
    compileOnly("org.teavm:teavm-core:0.17.0")
}

kotlin {
    jvmToolchain(21)
}

teavm {
    js {
        mainClass.set("PlaygroundKt")
        // The generator reads PGlite synchronously, PGlite answers with Promises: TeaVM's threads wait for them,
        // see playground.Pglite.
        asyncEnabled.set(true)
        obfuscated.set(providers.gradleProperty("obfuscate").map { it.toBoolean() }.orElse(true))
    }
}

application {
    mainClass.set("PlaygroundKt")
}

// For comparing the JavaScript output with the JVM's: java -cp <this> PlaygroundKt "$(cat pgen-spec.json)" '<options>'
tasks.register("printRuntimeClasspath") {
    val cp = sourceSets.main.get().runtimeClasspath
    doLast { println(cp.asPath) }
}

// PGlite (PostgreSQL compiled to WebAssembly) and its pgvector extension, from npm: the page runs the schema in it
// and the generator reads the spec from it. Pinned and checked against npm's integrity hash.
data class NpmPackage(val name: String, val version: String, val integrity: String) {
    val fileName get() = "${name.substringAfter('/')}-$version.tgz"
    val url get() = "https://registry.npmjs.org/$name/-/$fileName"
}

val npmPackages = mapOf(
    "pglite" to NpmPackage(
        name = "@electric-sql/pglite",
        version = "0.6.1",
        integrity = "sha512-vdKk6mgzw8uqouCyPa20eNhPafF1OI5LXTvdWBj2plJhDHT2j5ohDdVdZUClJrWwU5MZZB018z68qZec/JmjRw==",
    ),
    "pglite-pgvector" to NpmPackage(
        name = "@electric-sql/pglite-pgvector",
        version = "0.1.1",
        integrity = "sha512-9TbcAjBrasPAR1mt80CSZPtFR4aBzfh8SHsCPOF3BHdl9DwSssn8zlZBi0ZfYpO9ExWOsGeqPKh5vjn2a6yeAg==",
    ),
)

val downloadNpmPackages = tasks.register("downloadNpmPackages") {
    val packages = npmPackages.values.toList()
    val dir = layout.buildDirectory.dir("npm")
    inputs.property("packages", packages.map { "${it.url} ${it.integrity}" })
    outputs.dir(dir)
    doLast {
        for (pkg in packages) {
            val file = dir.get().file(pkg.fileName).asFile
            fun integrity(bytes: ByteArray) =
                "sha512-" + Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-512").digest(bytes))
            if (file.exists() && integrity(file.readBytes()) == pkg.integrity) continue
            val bytes = URI(pkg.url).toURL().readBytes()
            val actual = integrity(bytes)
            check(actual == pkg.integrity) { "${pkg.url}: integrity $actual, expected ${pkg.integrity}" }
            file.apply { parentFile.mkdirs() }.writeBytes(bytes)
        }
    }
}

// The static site: the page, the generator compiled to JavaScript and PGlite, e.g. for GitHub Pages.
// Serve it over HTTP (PGlite is an ES module), e.g. `python3 -m http.server -d build/site 8080`.
tasks.register<Sync>("site") {
    from("web")
    from(tasks.named("generateJavaScript"))
    for ((dirName, pkg) in npmPackages) {
        from(downloadNpmPackages.map { tarTree(it.outputs.files.singleFile.resolve(pkg.fileName)) }) {
            include("package/dist/**", "package/LICENSE")
            // only what the browser loads: no source maps, CommonJS builds or typings
            exclude("**/*.map", "**/*.cjs", "**/*.d.ts", "**/*.d.cts")
            // package/dist/index.js -> vendor/pglite/index.js
            eachFile {
                val segments = relativePath.segments
                val inPackage = if (segments.getOrNull(1) == "dist") segments.drop(2) else segments.drop(1)
                relativePath = RelativePath(true, "vendor", dirName, *inPackage.toTypedArray())
            }
            includeEmptyDirs = false
        }
    }
    val siteDir = layout.buildDirectory.dir("site")
    into(siteDir)
    // The pgen version in the footer: the release's, e.g. -PpgenVersion=1.2.3 in the publish workflow.
    val version = providers.gradleProperty("pgenVersion").getOrElse("dev")
    inputs.property("pgenVersion", version)
    // A new version of the generator gets a new URL, so that browsers don't run a cached one.
    doLast {
        val dir = siteDir.get().asFile
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(dir.resolve("playground.js").readBytes())
            .joinToString("") { "%02x".format(it) }.take(12)
        val index = dir.resolve("index.html")
        index.writeText(
            index.readText()
                .replace("""src="playground.js"""", """src="playground.js?v=$hash"""")
                .replace("@PGEN_VERSION@", version)
                .replace("@PGLITE_VERSION@", npmPackages.getValue("pglite").version)
        )
    }
}
