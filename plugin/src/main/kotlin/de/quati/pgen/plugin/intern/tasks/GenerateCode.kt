package de.quati.pgen.plugin.intern.tasks

import de.quati.pgen.plugin.intern.model.config.Config
import de.quati.pgen.plugin.intern.model.spec.PgenSpec
import de.quati.pgen.plugin.intern.service.DirectorySyncService
import de.quati.pgen.plugin.intern.service.OutputSink
import de.quati.pgen.plugin.intern.codegen.CodeGenContext
import de.quati.pgen.plugin.intern.codegen.sync
import de.quati.pgen.plugin.intern.codegen.syncQueries
import de.quati.pgen.plugin.intern.codegen.syncSchemaUtils
import org.slf4j.Logger


/**
 * Generates the Kotlin code of [spec] into [codeSink] (paths relative to the directory of the root package), and the
 * OpenAPI files, if configured, into the sink [oasSink] gives.
 */
internal fun generateCode(
    config: Config,
    spec: PgenSpec,
    codeSink: OutputSink,
    oasSink: (Config.Oas) -> OutputSink,
    logger: Logger,
) {
    generateOas(config, spec = spec, sink = oasSink, logger = logger)
    DirectorySyncService(
        sink = codeSink,
        name = "pgen code",
        logger = logger,
    ).useWith {
        config.forEachCodeGenContext(spec) {
            dbSpec.enums.forEach { sync(it) }
            dbSpec.compositeTypes.forEach { sync(it) }
            dbSpec.domains.filter { it.ref !in typeMappings }.forEach { sync(it) }
            dbSpec.tables.map { it.update() }
                .also { syncQueries(it) }
                .forEach { sync(it) }
            sync(dbSpec.statements)
            syncSchemaUtils(dbSpec.allObjects)
            syncOasMappers()
        }
    }
}

context(c: CodeGenContext)
private fun DirectorySyncService.syncOasMappers() {
    val mapperConfig = c.oas?.mapper ?: return
    val oasTables = getOasTables().takeIf { it.isNotEmpty() } ?: return
    val enums = getOasCommon()?.enums ?: emptyList()
    with(mapperConfig) {
        enums.forEach { sync(it) }
        oasTables.forEach { sync(it) }
    }
}
