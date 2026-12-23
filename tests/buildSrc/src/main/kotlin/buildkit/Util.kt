package buildkit

import org.gradle.api.Project
import org.gradle.api.tasks.Exec
import org.gradle.internal.os.OperatingSystem
import org.gradle.kotlin.dsl.register

fun Project.registerStartDbTask(
    profile: String,
) {
    // Its own Compose project per profile, so that the test projects can run in parallel: they would otherwise share
    // one, and one project's `down` could interfere with the databases of the others.
    val compose = "docker compose --project-name pgen-tests-$profile --profile $profile"
    tasks.register<Exec>("startDb") {
        outputs.upToDateWhen { false }
        runCmd("$compose up -d --force-recreate --wait")
    }
    tasks.register<Exec>("stopDb") {
        outputs.upToDateWhen { false }
        runCmd("$compose down")
    }
}

private fun Exec.runCmd(cmd: String) {
    if (OperatingSystem.current().isWindows) {
        commandLine("cmd", "/c", cmd)
    } else {
        commandLine("bash", "-lc", cmd)
    }
}