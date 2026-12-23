// Adds the task `resolveDependencies`: downloads the external dependencies of all configurations, without compiling
// anything or needing the database. The job `dependencies` in check.yml uses it to fill the cache of the other jobs.
allprojects {
    tasks.register("resolveDependencies") {
        notCompatibleWithConfigurationCache("resolves the project's configurations")
        doLast {
            // A failed download fails the task, so that an incomplete cache is never saved.
            (project.buildscript.configurations + project.configurations)
                .filter { it.isCanBeResolved }
                .forEach { configuration ->
                    configuration.incoming
                        .artifactView { componentFilter { it is ModuleComponentIdentifier } }
                        .files.files
                }
        }
    }
}
