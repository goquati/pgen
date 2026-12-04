package de.quati.pgen.plugin.intern.tasks

import de.quati.pgen.plugin.intern.model.config.Config
import de.quati.pgen.plugin.intern.service.FileSystemOutputSink
import de.quati.pgen.plugin.intern.service.db.JdbcSqlExecutor
import de.quati.pgen.plugin.intern.util.parseStatements
import org.gradle.api.file.Directory
import org.gradle.api.logging.Logger
import kotlin.io.path.createParentDirectories
import kotlin.io.path.notExists
import kotlin.io.path.readText
import kotlin.io.path.writeText

// The tasks of the Gradle plugin: with a database over JDBC and the file system. The generator itself
// (generateSpec, generateCode) needs neither, see PlaygroundEntry.

internal fun generateSpecFile(config: Config) {
    val spec = generateSpec(
        config = config,
        executor = { db -> JdbcSqlExecutor(db.connection ?: error("no DB connection config defined")) },
        statements = { db -> parseStatements(db.statementScripts) },
    )
    config.requireSpecFilePath().createParentDirectories().writeText(spec.encodeToYaml())
}

internal fun generateCodeFromSpecFile(
    config: Config,
    outputPath: Directory,
    logger: Logger,
) {
    val specFilePath = config.requireSpecFilePath()
    if (specFilePath.notExists())
        error("Pgen spec file does not exist: '$specFilePath'")
    generateCode(
        config = config,
        spec = decodePgenSpec(specFilePath.readText()),
        codeSink = FileSystemOutputSink(outputPath.dir(config.packageName.parts.joinToString("/")).asFile.toPath()),
        oasSink = { oas -> FileSystemOutputSink(oas.oasRootPath) },
        logger = logger,
    )
}
