package de.quati.pgen.plugin.intern.service.db

import de.quati.pgen.plugin.intern.model.spec.Column
import de.quati.pgen.plugin.intern.model.spec.Column.Type
import de.quati.pgen.plugin.intern.model.spec.SchemaName
import de.quati.pgen.plugin.intern.model.spec.SqlObjectName
import de.quati.pgen.plugin.intern.service.db.TypeData.Companion.parseTypeData


internal data class ColumnData(
    val pos: Int,
    val tableSchema: SchemaName,
    val tableName: String,
    val columnName: String,
    val isNullable: Boolean,
    val columnDefault: String?,
    val generated: Column.Generated?,
    val typeData: TypeData,
) {
    companion object {
        fun SqlRow.parseColumnData(): ColumnData {
            return ColumnData(
                pos = getInt("pos"),
                tableSchema = getString("table_schema")!!.let(::SchemaName),
                tableName = getString("table_name")!!,
                columnName = getString("column_name")!!,
                isNullable = getBoolean("is_nullable"),
                columnDefault = getString("column_default"),
                generated = parseGenerated(),
                typeData = parseTypeData(),
            )
        }

        private fun SqlRow.parseGenerated(): Column.Generated? = when {
            getString("is_generated") == "ALWAYS" -> Column.Generated.COMPUTED
            else -> when (val generation = getString("identity_generation")) {
                null -> null
                "ALWAYS" -> Column.Generated.IDENTITY_ALWAYS
                "BY DEFAULT" -> Column.Generated.IDENTITY_BY_DEFAULT
                else -> error("unknown identity generation '$generation'")
            }
        }
    }
}

internal data class TypeData(
    val domainSchema: SchemaName?,
    val domainName: String?,
    val innerTypeSchema: SchemaName,
    val innerTypeName: String,
    val numericPrecision: Int?,
    val numericScale: Int?,
    val typeCategory: String?,
    val elementTypeCategory: String?,
) {
    companion object {
        fun SqlRow.parseTypeData(): TypeData {
            return TypeData(
                domainSchema = getString("domain_schema")?.let(::SchemaName),
                domainName = getString("domain_name"),
                innerTypeSchema = getString("inner_type_schema")!!.let(::SchemaName),
                innerTypeName = getString("inner_type_name")!!,
                numericPrecision = getIntOrNull("numeric_precision"),
                numericScale = getIntOrNull("numeric_scale"),
                typeCategory = getString("type_category"),
                elementTypeCategory = getString("element_type_category"),
            )
        }
    }
}