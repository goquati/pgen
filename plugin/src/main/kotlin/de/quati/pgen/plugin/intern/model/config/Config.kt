package de.quati.pgen.plugin.intern.model.config

import com.squareup.kotlinpoet.ClassName
import de.quati.kotlin.util.poet.PackageName
import de.quati.pgen.plugin.CRUD
import de.quati.pgen.plugin.intern.model.spec.Column
import de.quati.pgen.plugin.intern.model.spec.DbName
import de.quati.pgen.plugin.intern.model.spec.SqlObjectName
import java.nio.file.Path

internal data class Config(
    val dbConfigs: List<Db>,
    val packageName: PackageName,
    /** Not set in the browser playground, which has no file system. */
    val specFilePath: Path?,
    val connectionType: ConnectionType,
    val oas: Oas?,
    val uuidType: UuidType,
) {
    fun requireSpecFilePath(): Path = specFilePath ?: error("no path pgen spec file defined")

    fun toGlobalConfig() = Global(
        packageName = packageName,
        connectionType = connectionType,
        uuidType = uuidType,
    )

    enum class ConnectionType {
        JDBC, R2DBC
    }

    enum class UuidType {
        JAVA, KOTLIN
    }

    data class Global(
        val packageName: PackageName,
        val connectionType: ConnectionType,
        val uuidType: UuidType,
    )

    data class Oas(
        val title: String,
        val version: String,
        val oasRootPath: Path,
        val oasCommonName: String,
        val pathPrefix: String,
        val mapper: Mapper?,
        val localConfigContext: LocalConfigContext?,
        val defaultIgnoreFields: Set<String>,
        val defaultIgnoreFieldsAtCreate: Set<String>,
        val defaultIgnoreFieldsAtUpdate: Set<String>,
    ) {
        data class LocalConfigContext(
            val type: ClassName,
            val atMethods: Set<CRUD>,
        )

        data class Table(
            val name: SqlObjectName,
            val ignoreFields: Set<String>,
            val ignoreFieldsAtCreate: Set<String>,
            val ignoreFieldsAtUpdate: Set<String>,
            val ignoreMethods: Set<CRUD>,
        )

        data class Mapper(
            val packageOasModel: String,
        )
    }

    data class Db(
        val dbName: DbName,
        val connection: Connection?,
        val tableFilter: SqlObjectFilter,
        val statementScripts: Set<Path>,
        val typeMappings: Set<TypeMapping>,
        val enumMappings: Set<EnumMapping>,
        val typeOverwrites: Set<TypeOverwrite>,
        val columnTypeMappings: Set<Column.Type.CustomType>,
        val flyway: Flyway?,
        val oasTables: List<Oas.Table>,
    ) {
        data class Flyway(
            val migrationDirectory: Path,
        )

        data class Connection(
            val url: String,
            val user: String,
            val password: String,
        )
    }
}