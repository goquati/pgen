package de.quati.pgen.plugin.intern.tasks

import de.quati.pgen.plugin.intern.model.config.Config
import de.quati.pgen.plugin.intern.model.config.SqlObjectFilter
import de.quati.pgen.plugin.intern.model.spec.Column
import de.quati.pgen.plugin.intern.model.spec.PgenSpec
import de.quati.pgen.plugin.intern.model.spec.Statement
import de.quati.pgen.plugin.intern.service.db.DbServicePostgres
import de.quati.pgen.plugin.intern.codegen.toSqlObjectNameOrNull
import de.quati.pgen.plugin.intern.service.db.DbService
import de.quati.pgen.plugin.intern.service.db.SqlExecutor


/**
 * Extracts the spec of each DB of [config] from the database [executor] connects to, with the named statements
 * [statements] reads for it.
 */
internal fun generateSpec(
    config: Config,
    executor: (Config.Db) -> SqlExecutor,
    statements: (Config.Db) -> List<Statement.Raw>,
): PgenSpec {
    val databases = config.dbConfigs.map { configDb ->
        generateDbSpec(configDb, executor = executor(configDb), rawStatements = statements(configDb))
    }
    return PgenSpec(
        databases = databases.sortedBy { it.name },
    )
}

internal fun generateDbSpec(
    config: Config.Db,
    executor: SqlExecutor,
    rawStatements: List<Statement.Raw>,
): PgenSpec.Database {
    val dbService: DbService = DbServicePostgres(
        columnTypeMappings = config.columnTypeMappings,
        executor = executor,
    )

    return dbService.use { dbService ->
        val statements = dbService.getStatements(rawStatements)
        val tables = dbService.getTablesWithForeignTables(config.tableFilter)
        val allColumnTypes = tables.asSequence().flatMap { it.columns }.map { it.type }
            .map { if (it is Column.Type.NonPrimitive.Array) it.element else it }.toSet()

        val additionalDomainTypes = with(dbService) {
            val actualNames = allColumnTypes.mapNotNull { it.toSqlObjectNameOrNull() }.toSet()
            val refNames = allColumnTypes.filterIsInstance<Column.Type.Reference>().map { it.name }.toSet()
            val mappedNames = config.typeMappings.map { it.sqlType }.toSet()
            val missingNames = refNames - actualNames - mappedNames
            val filter = SqlObjectFilter.Objects(missingNames)
            val foundObjects = dbService.getDomainTypes(filter)
            val notFoundNames = missingNames - foundObjects.map { it.ref }.toSet()
            if (notFoundNames.isNotEmpty())
                error(
                    "unsupported column types $notFoundNames, map them via typeMappings, " +
                        "e.g. add(\"${notFoundNames.first()}\", clazz = \"kotlin.String\")"
                )
            foundObjects
        }

        val enumNames =
            allColumnTypes.filterIsInstance<Column.Type.NonPrimitive.Enum>().map { it.ref }.toSet()
        val compositeTypeNames =
            allColumnTypes.filterIsInstance<Column.Type.NonPrimitive.Composite>().map { it.ref }.toSet()
        val enums = dbService.getEnums(enumNames)
        val compositeTypes = dbService.getCompositeTypes(compositeTypeNames)
        PgenSpec.Database(
            name = config.dbName,
            tables = tables.sortedBy { it.name },
            enums = enums.sortedBy { it.name },
            compositeTypes = compositeTypes.sortedBy { it.name },
            additionalDomainTypes = additionalDomainTypes.sortedBy { it.ref },
            statements = statements.sortedBy { it.name },
        )
    }
}
