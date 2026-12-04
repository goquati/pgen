package de.quati.pgen.plugin.intern.codegen

import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.ParameterizedTypeName.Companion.parameterizedBy
import com.squareup.kotlinpoet.asTypeName
import de.quati.kotlin.util.poet.PackageName
import de.quati.kotlin.util.poet.dsl.buildFileSpec
import de.quati.kotlin.util.poet.toCamelCase
import de.quati.pgen.plugin.intern.model.config.Config
import de.quati.pgen.plugin.intern.model.oas.EnumOasData
import de.quati.pgen.plugin.intern.model.oas.TableOasData
import de.quati.pgen.plugin.intern.model.spec.Enum
import de.quati.pgen.plugin.intern.model.spec.SqlObject
import de.quati.pgen.plugin.intern.model.spec.Statement
import de.quati.pgen.plugin.intern.model.spec.Table
import de.quati.pgen.plugin.intern.model.spec.Column.Type.NonPrimitive.Domain
import de.quati.pgen.plugin.intern.model.spec.CompositeType
import de.quati.pgen.plugin.intern.model.spec.SchemaName
import de.quati.pgen.plugin.intern.service.DirectorySyncService
import de.quati.pgen.plugin.intern.codegen.oas.addEnumMapper
import de.quati.pgen.plugin.intern.codegen.oas.addTableMapper
import de.quati.pgen.plugin.intern.codegen.oas.addTableService
import java.time.OffsetDateTime

internal object Poet {
    val json = ClassName("kotlinx.serialization.json", "Json")
    val jsonElement = ClassName("kotlinx.serialization.json", "JsonElement")
    val jsonObject = ClassName("kotlinx.serialization.json", "JsonObject")

    val dateTimePeriod = ClassName("kotlinx.datetime", "DateTimePeriod")
    val instant = ClassName("kotlin.time", "Instant")
    val localTime = ClassName("kotlinx.datetime", "LocalTime")
    val localDate = ClassName("kotlinx.datetime", "LocalDate")
    val offsetDateTime = OffsetDateTime::class.asTypeName()

    val flowSingle = ClassName("kotlinx.coroutines.flow", "single")
    val flow = ClassName("kotlinx.coroutines.flow", "Flow")
    val generateChannelFlow = ClassName("kotlinx.coroutines.flow", "channelFlow")
    val trySendBlocking = ClassName("kotlinx.coroutines.channels", "trySendBlocking")

    object Jdbc {
        val PGobject = ClassName("org.postgresql.util", "PGobject")
    }

    object R2dbc {
        val codecRegistrar = ClassName("io.r2dbc.postgresql.extension", "CodecRegistrar")
        val enumCodec = ClassName("io.r2dbc.postgresql.codec", "EnumCodec")
    }

    val flowSingleOrNull = ClassName("kotlinx.coroutines.flow", "singleOrNull")
    val channelFlow = ClassName("kotlinx.coroutines.flow", "channelFlow")
    val flowMap = ClassName("kotlinx.coroutines.flow", "map")
    val generateFlow = ClassName("kotlinx.coroutines.flow", "flow")
    val flowEmitAll = ClassName("kotlinx.coroutines.flow", "emitAll")
    val flowFilterNotNull = ClassName("kotlinx.coroutines.flow", "filterNotNull")

    context(c: CodeGenContext)
    private val SchemaName.utilObjectName
        get() = c.dbSpec.name.name.toCamelCase(capitalized = true) + "Schema" + name.toCamelCase(capitalized = true)

    context(c: CodeGenContext)
    fun schemaUtilObject(schema: SchemaName) =
        schema.packageName.className(schema.utilObjectName)

    context(c: CodeGenContext)
    fun schemaUtilObjectEvent(schema: SchemaName) =
        schema.packageName.className(schema.utilObjectName, "Event")

    object Exposed {

        private val packageName = PackageName("org.jetbrains.exposed.v1")
        private val packageNameCore = packageName.plus("core")
        private val packageNameJson = packageName.plus("json")
        private val packageNameDatetime = packageName.plus("datetime")

        context(c: CodeGenContext)
        private fun getDbPackage() = when (c.connectionType) {
            Config.ConnectionType.JDBC -> packageName.plus("jdbc")
            Config.ConnectionType.R2DBC -> packageName.plus("r2dbc")
        }

        val preparedStatementApi = packageNameCore.plus("statements.api").className("PreparedStatementApi")
        val date = packageNameDatetime.className("date")
        val time = packageNameDatetime.className("time")
        val timestamp = packageNameDatetime.className("timestamp")
        val timestampWithTimeZone = packageNameDatetime.className("timestampWithTimeZone")
        val kotlinLocalDateColumnType = packageNameDatetime.className("KotlinLocalDateColumnType")
        val kotlinLocalTimeColumnType = packageNameDatetime.className("KotlinLocalTimeColumnType")
        val kotlinInstantColumnType = packageNameDatetime.className("KotlinInstantColumnType")
        val kotlinOffsetDateTimeColumnType = packageNameDatetime.className("KotlinOffsetDateTimeColumnType")

        val customFunction = packageNameCore.className("CustomFunction")
        val table = packageNameCore.className("Table")
        val primaryKey = packageNameCore.className("Table", "PrimaryKey")
        val column = packageNameCore.className("Column")
        val alias = packageNameCore.className("Alias")
        val resultRow = packageNameCore.className("ResultRow")
        val decimalColumnType = packageNameCore.className("DecimalColumnType")
        val longColumnType = packageNameCore.className("LongColumnType")
        val booleanColumnType = packageNameCore.className("BooleanColumnType")
        val binaryColumnType = packageNameCore.className("BinaryColumnType")
        val textColumnType = packageNameCore.className("TextColumnType")
        val integerColumnType = packageNameCore.className("IntegerColumnType")
        val floatColumnType = packageNameCore.className("FloatColumnType")
        val doubleColumnType = packageNameCore.className("DoubleColumnType")
        val shortColumnType = packageNameCore.className("ShortColumnType")
        val eq = packageNameCore.className("eq")
        val and = packageNameCore.className("and")
        val sqlExpressionBuilder = packageNameCore.className("SqlExpressionBuilder")
        val opBoolean = packageNameCore.className("Op").parameterizedBy(Boolean::class.asTypeName())
        val fieldSet = packageNameCore.className("FieldSet")

        val jsonColumn = packageNameJson.className("json")

        context(c: CodeGenContext)
        fun updateReturning() = getDbPackage().className("updateReturning")

        context(c: CodeGenContext)
        fun insertReturning() = getDbPackage().className("insertReturning")

        context(c: CodeGenContext)
        fun selectAll() = getDbPackage().className("selectAll")

        context(c: CodeGenContext)
        fun deleteWhere() = getDbPackage().className("deleteWhere")

        context(c: CodeGenContext)
        fun query() = getDbPackage().className("Query")

        /** The transaction class of the connection type: only it has `exec` for raw SQL. */
        context(c: CodeGenContext)
        fun transaction() = getDbPackage().className(
            when (c.connectionType) {
                Config.ConnectionType.JDBC -> "JdbcTransaction"
                Config.ConnectionType.R2DBC -> "R2dbcTransaction"
            }
        )

        context(c: CodeGenContext)
        fun transactionFun() = getDbPackage().className(
            "transactions",
            when (c.connectionType) {
                Config.ConnectionType.JDBC -> "transaction"
                Config.ConnectionType.R2DBC -> "suspendTransaction"
            }
        )

        context(c: CodeGenContext)
        fun database() = getDbPackage().className(
            when (c.connectionType) {
                Config.ConnectionType.JDBC -> "Database"
                Config.ConnectionType.R2DBC -> "R2dbcDatabase"
            }
        )
    }

    object QuatiUtil {
        private val packageName = PackageName("de.quati.kotlin.util")
        val option = packageName.className("Option")
        val optionTakeSome = packageName.className("takeSome")
        val optionMap = packageName.className("map")
        val exception = packageName.className("QuatiException")
    }


    object Pgen {
        private val packageNamePgen = PackageName("de.quati.pgen")

        object Core {
            private val packageNameCore = packageNamePgen.plus("core")

            val pgenTable = packageNameCore.className("PgenTable")
            val pgenWalEventTable = packageNameCore.className("PgenWalEventTable")
            val columnValueSet = packageNameCore.className("ColumnValueSet")
            val columnValue = packageNameCore.className("ColumnValue")

            val fKeyConstraint = packageNameCore.className("Constraint", "ForeignKey")
            val pKeyConstraint = packageNameCore.className("Constraint", "PrimaryKey")
            val uniqueConstraint = packageNameCore.className("Constraint", "Unique")
            val checkConstraint = packageNameCore.className("Constraint", "Check")
            val notNullConstraint = packageNameCore.className("Constraint", "NotNull")

            object Util {
                private val packageNameCoreUtil = packageNameCore.plus("util")
                val parseColumn = packageNameCoreUtil.className("parseColumn")
                val parseColumnNullable = packageNameCoreUtil.className("parseColumnNullable")
                val getColumnWithAlias = packageNameCoreUtil.className("get")
                val pgenExpression = packageNameCoreUtil.className("PgenExpression")
            }

            object Column {
                private val packageNameCoreColumn = packageNameCore.plus("column")

                val compositeColumnType = packageNameCoreColumn.className("CompositeColumnType")

                val domainType = packageNameCoreColumn.className("domainType")
                val domainTypeColumn = packageNameCoreColumn.className("DomainTypeColumn")
                val domainColumnType = packageNameCoreColumn.className("DomainColumnType")

                val getArrayColumnType = packageNameCoreColumn.className("getArrayColumnType")

                val defaultJsonColumnType = packageNameCoreColumn.className("DefaultJsonColumnType")
                val unconstrainedNumericColumnType = packageNameCoreColumn.className("UnconstrainedNumericColumnType")

                val pgStructFieldConverter = packageNameCoreColumn.className("PgStructFieldConverter")
                val pgStructField = packageNameCoreColumn.className("PgStructField")
                val pgStructFieldJoin = packageNameCoreColumn.className("join")
            }
        }

        object Shared {
            private val packageNameShared = packageNamePgen.plus("shared")
            val stringLike = packageNameShared.className("StringLike")
            val regClass = packageNameShared.className("RegClass")
            val pgenEnum = packageNameShared.className("PgenEnum")
            val multiRange = packageNameShared.className("PgenMultiRange")
            val tableNameWithSchema = packageNameShared.className("TableNameWithSchema")
            val walEvent = packageNameShared.className("WalEvent")
            val walEventChange = packageNameShared.className("WalEvent", "Change")
            val walEventChangePayload = packageNameShared.className("WalEvent", "Change", "Payload")
            val walEventMetaData = packageNameShared.className("WalEvent", "MetaData")
            val walEventMessage = packageNameShared.className("WalEvent", "Message")
        }

        context(c: CodeGenContext)
        val Driver
            get() = when (c.connectionType) {
                Config.ConnectionType.JDBC -> IDriver.Jdbc
                Config.ConnectionType.R2DBC -> IDriver.R2dbc
            }

        sealed class IDriver(packageNameDriver: PackageName) {
            protected val packageNameDriverColumnType = packageNameDriver.plus("column")
            protected val packageNameDriverUtil = packageNameDriver.plus("util")
            val regClassColumn = packageNameDriverColumnType.className("regClass")
            val regClassColumnType = packageNameDriverColumnType.className("RegClassColumnType")
            val pgVector = packageNameDriverColumnType.className("pgVector")
            val pgVectorColumnType = packageNameDriverColumnType.className("PgVectorColumnType")
            val int4RangeColumnType = packageNameDriverColumnType.className("Int4RangeColumnType")
            val int8RangeColumnType = packageNameDriverColumnType.className("Int8RangeColumnType")
            val int4MultiRangeColumnType = packageNameDriverColumnType.className("Int4MultiRangeColumnType")
            val int8MultiRangeColumnType = packageNameDriverColumnType.className("Int8MultiRangeColumnType")
            val int4Range = packageNameDriverColumnType.className("int4Range")
            val int8Range = packageNameDriverColumnType.className("int8Range")
            val int4MultiRange = packageNameDriverColumnType.className("int4MultiRange")
            val int8MultiRange = packageNameDriverColumnType.className("int8MultiRange")
            val citextColumnType = packageNameDriverColumnType.className("CitextColumnType")
            val citext = packageNameDriverColumnType.className("citext")
            val textBackedColumnType = packageNameDriverColumnType.className("TextBackedColumnType")
            val intervalColumnType = packageNameDriverColumnType.className("IntervalColumnType")
            val interval = packageNameDriverColumnType.className("interval")
            val pgenEnum = packageNameDriverColumnType.className("pgenEnum")
            val pgenEnumArray = packageNameDriverColumnType.className("pgenEnumArray")
            val pgenEnumColumnType = packageNameDriverColumnType.className("pgenEnumColumnType")

            object Jdbc : IDriver(packageNameDriver = packageNamePgen.plus("jdbc"))
            object R2dbc : IDriver(packageNameDriver = packageNamePgen.plus("r2dbc")) {
                val pgenUuidArray = packageNameDriverColumnType.className("pgenUuidArray")
                val pgenDomainArray = packageNameDriverColumnType.className("pgenDomainArray")
                val setLocalConfig = packageNameDriverUtil.className("setLocalConfig")
            }
        }
    }
}

context(c: CodeGenContext)
private fun SqlObject.toTypeSpec() = when (this) {
    is Enum -> toTypeSpecInternal()
    is Table -> toTypeSpecInternal()
    is Domain -> toTypeSpecInternal()
    is CompositeType -> toTypeSpecInternal()
}

context(c: CodeGenContext)
internal fun FileSpec.Builder.add(obj: SqlObject) {
    val spec = obj.toTypeSpec()
    addType(spec)
}

context(c: CodeGenContext)
internal fun DirectorySyncService.sync(
    obj: SqlObject,
    block: FileSpec.Builder.() -> Unit = {},
) {
    val fileName = "${obj.name.prettyName}.kt"
    sync(
        relativePath = obj.name.packageName.toRelativePath(fileName),
        content = buildFileSpec(
            packageName = obj.name.packageName,
            name = fileName,
            block = {
                add(obj)
                block()
            }
        )
    )
}

context(c: CodeGenContext)
internal fun DirectorySyncService.syncSchemaUtils(
    allObjects: Collection<SqlObject>,
) {
    allObjects.groupBy { it.name.schema }.forEach { (schema, objects) ->
        val fileName = "_PgenSchemaUtils.kt"
        sync(
            relativePath = schema.packageName.toRelativePath(fileName),
            content = buildFileSpec(
                packageName = schema.packageName,
                name = fileName,
                block = {
                    addSchemaUtils(schema = schema, allObjects = objects)
                }
            )
        )
    }

}

context(c: CodeGenContext)
internal fun DirectorySyncService.syncQueries(tables: Collection<Table>) {
    val fileName = "Queries.kt"
    sync(
        relativePath = c.poet.packageDb.toRelativePath(fileName),
        content = buildFileSpec(
            packageName = c.poet.packageDb,
            name = fileName,
            block = {
                tables.flatMap { it.toQueryFunctions() }.forEach {
                    addFunction(it)
                }
            }
        )
    )
}

context(c: CodeGenContext)
internal fun DirectorySyncService.sync(
    obj: Collection<Statement>,
    block: FileSpec.Builder.() -> Unit = {},
) {
    if (obj.isEmpty()) return
    val fileName = "Statements.kt"
    val packageName = c.poet.packageDb
    sync(
        relativePath = packageName.toRelativePath(fileName),
        content = buildFileSpec(
            packageName = packageName,
            name = fileName,
            block = {
                addStatements(obj)
                block()
            }
        )
    )
}

context(c: CodeGenContext, mapperConfig: Config.Oas.Mapper)
internal fun DirectorySyncService.sync(
    obj: EnumOasData,
    block: FileSpec.Builder.() -> Unit = {},
) {
    val fileName = "${obj.nameCapitalized}.kt"
    val packageName = c.poet.packageMapper
    sync(
        relativePath = packageName.toRelativePath(fileName),
        content = buildFileSpec(
            packageName = packageName,
            name = fileName,
            block = {
                addEnumMapper(obj)
                block()
            }
        )
    )
}

context(c: CodeGenContext, mapperConfig: Config.Oas.Mapper)
internal fun DirectorySyncService.sync(
    obj: TableOasData,
    block: FileSpec.Builder.() -> Unit = {},
) {
    run {
        val fileName = "${obj.nameCapitalized}.kt"
        val packageName = c.poet.packageMapper
        sync(
            relativePath = packageName.toRelativePath(fileName),
            content = buildFileSpec(
                packageName = packageName,
                name = fileName,
                block = {
                    addTableMapper(obj)
                    block()
                }
            )
        )
    }
    if (c.connectionType == Config.ConnectionType.R2DBC) {
        val fileName = obj.getOasServiceName() + ".kt"
        val packageName = c.poet.packageService
        sync(
            relativePath = packageName.toRelativePath(fileName),
            content = buildFileSpec(
                packageName = packageName,
                name = fileName,
                block = {
                    addTableService(obj)
                    block()
                }
            )
        )
    }
}

context(c: CodeGenContext)
internal fun PackageName.toRelativePath() = name.removePrefix(c.poet.rootPackageName.name)
    .trimStart('.').replace(".", "/")

context(c: CodeGenContext)
internal fun PackageName.toRelativePath(filename: String) = toRelativePath() + "/$filename"
