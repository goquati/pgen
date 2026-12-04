package de.quati.pgen.plugin

import de.quati.pgen.plugin.intern.service.InMemoryOutputSink
import de.quati.pgen.plugin.intern.service.db.MapSqlRow
import de.quati.pgen.plugin.intern.service.db.SqlExecutor
import de.quati.pgen.plugin.intern.service.db.SqlRow
import de.quati.pgen.plugin.intern.tasks.decodePgenSpec
import de.quati.pgen.plugin.intern.tasks.encodeToYaml
import de.quati.pgen.plugin.intern.tasks.generateCode
import de.quati.pgen.plugin.intern.tasks.generateSpec
import de.quati.pgen.plugin.intern.util.parseStatements
import org.slf4j.Logger

/**
 * Experimental: runs pgen without Gradle, JDBC or a file system, for the browser playground (TeaVM, with PGlite as
 * the database). [configure] is the body of the `pgen {}` DSL; connection, flyway, statement scripts and file paths
 * in it are ignored.
 */
public object PlaygroundEntry {
    /** The database the spec is extracted from. */
    public interface Database {
        public fun execute(sql: String)

        /**
         * The rows of a query, as maps from column name to value: `null`, the value's text, or a [List] of the
         * elements' text for an array.
         */
        public fun query(sql: String): List<Map<String, Any?>>
    }

    /**
     * Extracts the spec from [database], with the named [statements] (the content of a statements script). Returns the
     * content of `pgen-spec.json`, for [generateFromSpec].
     */
    public fun extractSpec(
        database: Database,
        statements: String,
        configure: ConfigBuilder.() -> Unit,
    ): String {
        val config = ConfigBuilder().apply(configure).build(requireSpecFilePath = false)
        val rawStatements = parseStatements(statements)
        val executor = object : SqlExecutor {
            override fun execute(sql: String) = database.execute(sql)
            override fun <T> query(sql: String, mapper: (SqlRow) -> T): List<T> =
                database.query(sql).map { mapper(MapSqlRow(it)) }

            override fun close() {}
        }
        return generateSpec(config, executor = { executor }, statements = { rawStatements }).encodeToYaml()
    }

    /** Generates the code of a spec given as text (the content of `pgen-spec.json`); returns the files by their path. */
    public fun generateFromSpec(
        spec: String,
        logger: Logger,
        configure: ConfigBuilder.() -> Unit,
    ): Map<String, String> {
        val config = ConfigBuilder().apply(configure).build(requireSpecFilePath = false)
        val codeSink = InMemoryOutputSink(prefix = config.packageName.parts.joinToString("/") + "/")
        val oasSink = InMemoryOutputSink(prefix = "openapi/")
        generateCode(
            config = config,
            spec = decodePgenSpec(spec),
            codeSink = codeSink,
            oasSink = { oasSink },
            logger = logger,
        )
        return codeSink.files + oasSink.files
    }
}
