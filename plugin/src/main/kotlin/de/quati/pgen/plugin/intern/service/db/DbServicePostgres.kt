package de.quati.pgen.plugin.intern.service.db

import de.quati.pgen.plugin.intern.model.config.SqlObjectFilter
import de.quati.pgen.plugin.intern.model.spec.Column
import de.quati.pgen.plugin.intern.model.spec.Enum
import de.quati.pgen.plugin.intern.model.spec.Column.Type
import de.quati.pgen.plugin.intern.model.spec.SchemaName
import de.quati.pgen.plugin.intern.model.spec.SqlObjectName
import de.quati.pgen.plugin.intern.model.spec.SqlStatementName
import de.quati.pgen.plugin.intern.model.spec.Statement
import de.quati.pgen.plugin.intern.model.spec.Table
import de.quati.pgen.plugin.intern.service.db.ColumnData.Companion.parseColumnData
import de.quati.pgen.plugin.intern.service.db.TypeData.Companion.parseTypeData
import org.intellij.lang.annotations.Language

internal class DbServicePostgres(
    columnTypeMappings: Collection<Type.CustomType>,
    private val executor: SqlExecutor,
) : DbService(columnTypeMappings = columnTypeMappings) {
    private fun execute(@Language("sql") query: String) = executor.execute(query)

    private fun <T> executeQuery(@Language("sql") query: String, mapper: (SqlRow) -> T): List<T> =
        executor.query(query, mapper)

    override fun getStatements(rawStatements: List<Statement.Raw>): List<Statement> {
        if (rawStatements.isEmpty()) return emptyList()
        fun Statement.Raw.preparedStmt() = "pgen_prepare_stmt_${name.lowercase()}"
        fun Statement.Raw.tempTable() = "pgen_temp_table_${name.lowercase()}"

        val statements = rawStatements.map { raw ->
            val inputTypes = runCatching {
                execute("PREPARE ${raw.preparedStmt()} AS\n${raw.preparedPsql};")
                // The internal type names (int4, not integer, the text of a regtype), in the order of the parameters.
                val result = executeQuery(
                    """
                    SELECT ty.typname AS type_name
                    FROM pg_catalog.pg_prepared_statements AS ps
                             CROSS JOIN LATERAL unnest(ps.parameter_types) WITH ORDINALITY AS p(type_oid, idx)
                             JOIN pg_catalog.pg_type AS ty ON ty.oid = p.type_oid
                    WHERE ps.name = '${raw.preparedStmt()}'
                    ORDER BY p.idx;
                    """.trimIndent()
                ) { rs -> rs.getString("type_name")!! }
                    .map(Type.Primitive::parse)
                execute("DEALLOCATE ${raw.preparedStmt()};")
                result
            }.getOrElse { error("Failed to extract input types of statement '${raw.name}': ${it.message}") }

            if (inputTypes.size != raw.uniqueSortedVariables.size)
                error("unexpected number of input columns in statement '${raw.name}'")

            val columns = runCatching {
                execute("CREATE TEMP TABLE ${raw.tempTable()} AS\n${raw.sql};")
                val result = getColumns(SqlObjectFilter.TempTable(setOf(raw.tempTable()))).values.single()
                execute("DROP TABLE ${raw.tempTable()};")
                result
            }.getOrElse { error("Failed to extract output types of statement '${raw.name}': ${it.message}") }

            Statement(
                name = SqlStatementName(name = raw.name),
                cardinality = raw.cardinality,
                variables = raw.allVariables,
                variableTypes = raw.uniqueSortedVariables.zip(inputTypes).toMap(),
                // Sorted as in the SELECT: the generated code reads the result columns by position.
                columns = columns.sortedBy { it.pos }.map { c ->
                    if (c.name.value in raw.nonNullColumns) c.copy(nullable = false) else c
                },
                sql = raw.preparedSql,
            )
        }

        val duplicateStatementNames = statements.groupingBy { it.name.prettyName }
            .eachCount().filter { it.value > 1 }.keys
        if (duplicateStatementNames.isNotEmpty())
            error("statements with duplicate names found: $duplicateStatementNames")
        return statements
    }

    override fun TypeData.getColumnTypeInner(): Type {
        val schema = innerTypeSchema
        val columnTypeName = innerTypeName
        val sqlTypeName = SqlObjectName(schema = schema, name = columnTypeName)
        if (columnTypeName.startsWith("_")) return Type.NonPrimitive.Array(
            this.copy(
                innerTypeName = columnTypeName.removePrefix("_"),
                typeCategory = elementTypeCategory!!
            ). getColumnType( )
        )

        if (schema != SchemaName.PgCatalog)
            return when (typeCategory) {
                "E" -> Type.NonPrimitive.Enum(sqlTypeName)
                "C" -> Type.NonPrimitive.Composite(sqlTypeName)
                "U" -> {
                    when (columnTypeName) {
                        Type.NonPrimitive.PgVector.VECTOR_NAME -> Type.NonPrimitive.PgVector(schema = schema)
                        else -> Type.Reference(sqlTypeName)
                    }
                }

                "S" -> when (columnTypeName) {
                    "citext" -> Type.Primitive.CITEXT
                    else -> Type.Reference(sqlTypeName)
                }

                else -> error("Unknown column type '$typeCategory' for column type '$schema:$columnTypeName'")
            }
        return when (columnTypeName) {
            "numeric" ->
                if (numericPrecision != null && numericScale != null)
                    Type.NonPrimitive.Numeric(precision = numericPrecision, scale = numericScale)
                else if (numericPrecision == null && numericScale == null)
                    Type.Primitive.UNCONSTRAINED_NUMERIC
                else
                    error("invalid numeric type, precision: $numericPrecision, scale: $numericScale")

            else -> Type.Primitive.parseOrNull(columnTypeName) ?: Type.Reference(sqlTypeName)
        }
    }

    override fun getDomainTypes(filter: SqlObjectFilter): List<Type.NonPrimitive.Domain> {
        if (filter.isEmpty()) return emptyList()
        return executeQuery(
            """select 
                   d.domain_schema     as domain_schema,
                   d.domain_name       as domain_name,
                   d.udt_schema        as inner_type_schema,
                   d.udt_name          as inner_type_name,
                   d.numeric_precision as numeric_precision,
                   d.numeric_scale     as numeric_scale,
                   ty.typcategory      as type_category,
                   tye.typcategory     as element_type_category
            from information_schema.domains as d
                     join pg_catalog.pg_namespace as na
                          on d.udt_schema = na.nspname
                     join pg_catalog.pg_type as ty
                          on ty.typnamespace = na.oid and ty.typname = d.udt_name
                     left join pg_catalog.pg_type as tye
                               on ty.typelem != 0 and tye.oid = ty.typelem
            where ${filter.toFilterString(schemaField = "d.domain_schema", tableField = "d.domain_name ")};
            """
        ) { row ->
            row.parseTypeData().getColumnType().let {
                it as? Type.NonPrimitive.Domain ?: error("expected domain type, got $it")
            }
        }
    }

    override fun getColumns(filter: SqlObjectFilter): Map<SqlObjectName, List<Column>> {
        if (filter.isEmpty()) return emptyMap()
        return executeQuery(
            """
            SELECT
                c.ordinal_position as pos,
                c.table_schema AS table_schema,
                c.table_name AS table_name,
                c.column_name AS column_name,
                c.domain_schema as domain_schema,
                c.domain_name as domain_name,
                c.is_nullable AS is_nullable,
                c.udt_schema AS inner_type_schema,
                c.udt_name AS inner_type_name,
                c.numeric_precision AS numeric_precision,
                c.numeric_scale AS numeric_scale,
                c.column_default AS column_default,
                c.identity_generation AS identity_generation,
                c.is_generated AS is_generated,
                ty.typcategory AS type_category,
                tye.typcategory AS element_type_category
            FROM information_schema.columns AS c
            JOIN pg_catalog.pg_namespace AS na
                ON c.udt_schema = na.nspname
            JOIN pg_catalog.pg_type AS ty
                ON ty.typnamespace = na.oid
                    AND ty.typname = c.udt_name
            LEFT JOIN pg_catalog.pg_type AS tye
                ON ty.typelem != 0
                    AND tye.oid = ty.typelem
            WHERE ${filter.toFilterString(schemaField = "c.table_schema", tableField = "c.table_name")};
            """
        ) { it.parseColumnData().parseColumn() }.groupBy({ it.first }, { it.second })
    }

    override fun getCompositeTypeFields(filter: SqlObjectFilter): Map<SqlObjectName, List<Column>> {
        return executeQuery(
            """
            SELECT a.attnum                                                              AS pos,
                   clsn.nspname                                                          AS table_schema,
                   cls.relname                                                           AS table_name,
                   a.attname                                                             AS column_name,
                   CASE
                       WHEN at.typtype = 'd'::"char" THEN atn.nspname
                       ELSE NULL::name
                       END::information_schema.sql_identifier                            AS domain_schema,
                   CASE
                       WHEN at.typtype = 'd'::"char" THEN at.typname
                       ELSE NULL::name
                       END::information_schema.sql_identifier                            AS domain_name,
                   true                                                                  AS is_nullable,
                   COALESCE(nbt.nspname, atn.nspname)::information_schema.sql_identifier AS inner_type_schema,
                   COALESCE(bt.typname, at.typname)::information_schema.sql_identifier   AS inner_type_name,
                   information_schema._pg_numeric_precision(
                           information_schema._pg_truetypid(a.*, at.*),
                           information_schema._pg_truetypmod(a.*, at.*)
                   )::information_schema.cardinal_number                                 AS numeric_precision,
                   information_schema._pg_numeric_scale(
                           information_schema._pg_truetypid(a.*, at.*),
                           information_schema._pg_truetypmod(a.*, at.*)
                   )::information_schema.cardinal_number                                 AS numeric_scale,
                   NULL                                                                  AS column_default,
                   NULL                                                                  AS identity_generation,
                   'NEVER'                                                               AS is_generated,
                   at.typcategory                                                        AS type_category,
                   ate.typcategory                                                       AS element_type_category
            FROM pg_catalog.pg_type AS t
                     JOIN pg_catalog.pg_class AS cls
                          ON cls.oid = t.typrelid
                     join pg_namespace as clsn
                          on cls.relnamespace = clsn.oid
                     JOIN pg_catalog.pg_attribute AS a
                          ON a.attrelid = cls.oid AND a.attnum > 0 AND NOT a.attisdropped
                     JOIN pg_catalog.pg_type AS at
                          ON at.oid = a.atttypid
                     LEFT JOIN pg_catalog.pg_type AS ate
                               ON at.typelem != 0 AND ate.oid = at.typelem
                     JOIN pg_catalog.pg_namespace AS atn
                          ON atn.oid = at.typnamespace
                     LEFT JOIN (pg_type bt JOIN pg_namespace nbt ON bt.typnamespace = nbt.oid)
                          ON at.typtype = 'd'::"char" AND at.typbasetype = bt.oid
            WHERE cls.relkind = 'c'
              and ${filter.toFilterString(schemaField = "clsn.nspname", tableField = "cls.relname")};
        """
        ) { it.parseColumnData().parseColumn() }.groupBy({ it.first }, { it.second })
    }

    override fun getPrimaryKeys(filter: SqlObjectFilter): Map<SqlObjectName, Table.PrimaryKey> {
        data class PrimaryKeyColumn(val keyName: String, val columnName: Column.Name, val idx: Int)

        if (filter.isEmpty()) return emptyMap()
        return executeQuery(
            """
                SELECT 
                    tc.table_schema,
                    tc.table_name,
                    kcu.column_name,
                    kcu.constraint_name,
                    kcu.ordinal_position
                FROM information_schema.table_constraints AS tc
                JOIN information_schema.key_column_usage AS kcu 
                    ON tc.constraint_name = kcu.constraint_name
                        AND tc.table_schema = kcu.table_schema
                WHERE tc.constraint_type = 'PRIMARY KEY'
                    AND ${filter.toFilterString(schemaField = "tc.table_schema", tableField = "tc.table_name")};
            """
        ) { resultSet ->
            val table = SqlObjectName(
                schema = SchemaName(resultSet.getString("table_schema")!!),
                name = resultSet.getString("table_name")!!,
            )
            table to PrimaryKeyColumn(
                keyName = resultSet.getString("constraint_name")!!,
                columnName = Column.Name(resultSet.getString("column_name")!!),
                idx = resultSet.getInt("ordinal_position")
            )
        }.groupBy({ it.first }, { it.second })
            .mapValues { (table, columns) ->
                Table.PrimaryKey(
                    name = columns.map { it.keyName }.distinct().singleOrNull()
                        ?: error("multiple primary keys for table $table"),
                    columns = columns.sortedBy { it.idx }.map { it.columnName },
                )
            }
    }

    override fun getForeignKeys(filter: SqlObjectFilter): Map<SqlObjectName, List<Table.ForeignKey>> {
        data class ForeignKeyMetaData(
            val name: String,
            val sourceTable: SqlObjectName,
            val targetTable: SqlObjectName,
        )

        if (filter.isEmpty()) return emptyMap()
        return executeQuery(
            """
            SELECT
                c.conname AS constraint_name,
                sn.nspname AS source_schema,
                st.relname AS source_table,
                sa.attname AS source_column,
                tn.nspname AS target_schema,
                tt.relname AS target_table,
                ta.attname AS target_column
            FROM pg_catalog.pg_constraint AS c
            JOIN pg_catalog.pg_class AS st ON st.oid = c.conrelid
            JOIN pg_catalog.pg_namespace AS sn ON sn.oid = st.relnamespace
            JOIN pg_catalog.pg_class AS tt ON tt.oid = c.confrelid
            JOIN pg_catalog.pg_namespace AS tn ON tn.oid = tt.relnamespace
            -- conkey and confkey pair the columns by position; information_schema.constraint_column_usage has no
            -- position, so joining it pairs every source column with every target column of a composite key.
            CROSS JOIN LATERAL unnest(c.conkey, c.confkey) WITH ORDINALITY AS k(source_attnum, target_attnum, idx)
            JOIN pg_catalog.pg_attribute AS sa ON sa.attrelid = c.conrelid AND sa.attnum = k.source_attnum
            JOIN pg_catalog.pg_attribute AS ta ON ta.attrelid = c.confrelid AND ta.attnum = k.target_attnum
            WHERE c.contype = 'f'
                -- A foreign key to a partitioned table has a copy on the same source table for each partition; only
                -- the constraint on the partitioned table itself is the user's.
                AND NOT EXISTS (
                    SELECT 1 FROM pg_catalog.pg_constraint AS parent
                    WHERE parent.oid = c.conparentid AND parent.conrelid = c.conrelid
                )
                AND ${filter.toFilterString(schemaField = "sn.nspname", tableField = "st.relname")}
                AND ${filter.toFilterString(schemaField = "tn.nspname", tableField = "tt.relname")}
            ORDER BY sn.nspname, st.relname, c.conname, k.idx;
            """
        ) { resultSet ->
            val meta = ForeignKeyMetaData(
                name = resultSet.getString("constraint_name")!!,
                sourceTable = SqlObjectName(
                    schema = SchemaName(resultSet.getString("source_schema")!!),
                    name = resultSet.getString("source_table")!!,
                ),
                targetTable = SqlObjectName(
                    schema = SchemaName(resultSet.getString("target_schema")!!),
                    name = resultSet.getString("target_table")!!,
                ),
            )
            val ref = Table.ForeignKey.KeyPair(
                sourceColumn = Column.Name(resultSet.getString("source_column")!!),
                targetColumn = Column.Name(resultSet.getString("target_column")!!),
            )
            meta to ref
        }
            .groupBy({ it.first }, { it.second })
            .map { (meta, refs) ->
                val key = Table.ForeignKey(
                    name = meta.name,
                    targetTable = meta.targetTable,
                    references = refs.distinct(),
                )
                meta.sourceTable to key
            }.groupBy({ it.first }, { it.second })
    }

    override fun getUniqueConstraints(filter: SqlObjectFilter): Map<SqlObjectName, List<Table.UniqueConstraint>> {
        if (filter.isEmpty()) return emptyMap()
        return executeQuery(
            """
             SELECT
                 tc.constraint_name as constraint_name,
                 tc.table_schema AS schema,
                 tc.table_name AS table_name
             FROM information_schema.table_constraints AS tc
             WHERE tc.constraint_type = 'UNIQUE'
                AND ${filter.toFilterString(schemaField = "tc.table_schema", tableField = "tc.table_name")};
            """
        ) { resultSet ->
            val table = SqlObjectName(
                schema = SchemaName(resultSet.getString("schema")!!),
                name = resultSet.getString("table_name")!!,
            )
            val name = resultSet.getString("constraint_name")!!
            table to name
        }
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.distinct().sorted().map { name -> Table.UniqueConstraint(name) } }
    }

    override fun getCheckConstraints(filter: SqlObjectFilter): Map<SqlObjectName, List<Table.CheckConstraint>> {
        if (filter.isEmpty()) return emptyMap()
        return executeQuery(
            """
             SELECT
                 tc.constraint_name as constraint_name,
                 tc.table_schema AS schema,
                 tc.table_name AS table_name
             FROM information_schema.table_constraints AS tc
             WHERE tc.constraint_type = 'CHECK'
                AND tc.constraint_name NOT LIKE '%_not_null'
                AND ${filter.toFilterString(schemaField = "tc.table_schema", tableField = "tc.table_name")};
            """
        ) { resultSet ->
            val table = SqlObjectName(
                schema = SchemaName(resultSet.getString("schema")!!),
                name = resultSet.getString("table_name")!!,
            )
            val name = resultSet.getString("constraint_name")!!
            table to name
        }
            .groupBy({ it.first }, { it.second })
            .mapValues { it.value.distinct().sorted().map { name -> Table.CheckConstraint(name) } }
    }

    override fun getEnums(enumNames: Set<SqlObjectName>): List<Enum> {
        val filter = SqlObjectFilter.Objects(enumNames)
        if (filter.isEmpty()) return emptyList()
        val enums = executeQuery(
            """
                SELECT 
                    na.nspname as enum_schema, 
                    ty.typname as enum_name, 
                    en.enumlabel as enum_value_label
                FROM pg_catalog.pg_type as ty
                JOIN pg_catalog.pg_namespace as na
                    ON ty.typnamespace = na.oid
                JOIN pg_catalog.pg_enum as en
                    ON en.enumtypid = ty.oid
                WHERE typcategory = 'E'
                    AND ${filter.toFilterString(schemaField = "na.nspname", tableField = "ty.typname")}
                -- A float: ALTER TYPE ... ADD VALUE ... BEFORE gives values like 0, -1 or 1.5.
                ORDER BY na.nspname, ty.typname, en.enumsortorder;
            """
        ) { resultSet ->
            val name = SqlObjectName(
                schema = SchemaName(resultSet.getString("enum_schema")!!),
                name = resultSet.getString("enum_name")!!,
            )
            name to resultSet.getString("enum_value_label")!!
        }
            .groupBy({ it.first }, { it.second })
            .map { (name, labels) -> Enum(name = name, fields = labels) }
        val missingEnums = enumNames - enums.map { it.name }.toSet()
        if (missingEnums.isNotEmpty())
            error("enums not found: $missingEnums")
        return enums
    }

    override fun close() {
        executor.close()
    }
}
