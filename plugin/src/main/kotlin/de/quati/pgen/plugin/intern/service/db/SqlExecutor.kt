package de.quati.pgen.plugin.intern.service.db

import de.quati.pgen.plugin.intern.model.config.Config
import java.io.Closeable
import java.sql.DriverManager
import java.sql.ResultSet

/**
 * Runs the SQL of [DbServicePostgres]: over JDBC in Gradle, or e.g. against PGlite in the browser playground, which
 * has no `java.sql`.
 */
internal interface SqlExecutor : Closeable {
    fun execute(sql: String)
    fun <T> query(sql: String, mapper: (SqlRow) -> T): List<T>
}

/** A row of a query result, read by column name with the conversions of JDBC. */
internal interface SqlRow {
    fun getString(name: String): String?

    /** `null` for SQL `NULL`. */
    fun getIntOrNull(name: String): Int?

    /** As in JDBC: 0 for SQL `NULL`. */
    fun getInt(name: String): Int = getIntOrNull(name) ?: 0

    /** As in JDBC: `false` for SQL `NULL`. */
    fun getBoolean(name: String): Boolean

    /** The elements of an array column, as text. */
    fun getStringList(name: String): List<String?>?
}

internal class JdbcSqlExecutor(connectionConfig: Config.Db.Connection) : SqlExecutor {
    private val connection by lazy {
        if ("postgresql" in connectionConfig.url)
            Class.forName("org.postgresql.Driver", true, this::class.java.classLoader) // forces init
        DriverManager.getConnection(
            connectionConfig.url,
            connectionConfig.user,
            connectionConfig.password,
        )
    }

    override fun execute(sql: String) {
        connection.createStatement().use { statement -> statement.execute(sql) }
    }

    override fun <T> query(sql: String, mapper: (SqlRow) -> T): List<T> {
        return connection.createStatement().use { statement ->
            statement.executeQuery(sql).use { rs ->
                val row = ResultSetRow(rs)
                buildList { while (rs.next()) add(mapper(row)) }
            }
        }
    }

    override fun close() {
        connection.close()
    }

    private class ResultSetRow(private val rs: ResultSet) : SqlRow {
        override fun getString(name: String): String? = rs.getString(name)
        override fun getIntOrNull(name: String): Int? = rs.getInt(name).takeIf { !rs.wasNull() }
        override fun getBoolean(name: String): Boolean = rs.getBoolean(name)
        override fun getStringList(name: String): List<String?>? =
            rs.getArray(name)?.let { array -> (array.array as Array<*>).map { it?.toString() } }
    }
}

/**
 * A row given as a map from column name to value: `null`, a [String] (the value's text) or a [List] of the elements
 * of an array. Reads them like JDBC reads PostgreSQL's text format.
 */
internal class MapSqlRow(private val values: Map<String, Any?>) : SqlRow {
    private fun value(name: String): Any? {
        if (name !in values) error("column '$name' not found in the result")
        return values[name]
    }

    override fun getString(name: String): String? = when (val v = value(name)) {
        null -> null
        is List<*> -> v.joinToString(",", "{", "}")
        else -> v.toString()
    }

    override fun getIntOrNull(name: String): Int? {
        val text = getString(name)?.trim() ?: return null
        return text.toIntOrNull() ?: text.toDouble().toInt()
    }

    override fun getBoolean(name: String): Boolean = when (getString(name)?.trim()?.lowercase()) {
        null -> false
        "1", "true", "t", "yes", "y", "on" -> true
        "0", "false", "f", "no", "n", "off" -> false
        else -> error("cannot read column '$name' as boolean: '${getString(name)}'")
    }

    override fun getStringList(name: String): List<String?>? = when (val v = value(name)) {
        null -> null
        is List<*> -> v.map { it?.toString() }
        else -> error("column '$name' is not an array: '$v'")
    }
}
