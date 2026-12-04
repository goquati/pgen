import de.quati.pgen.plugin.ConfigBuilder
import de.quati.pgen.plugin.PlaygroundEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.slf4j.Marker
import org.slf4j.event.Level
import org.slf4j.helpers.LegacyAbstractLogger
import org.slf4j.helpers.MessageFormatter
import org.teavm.jso.JSExport
import org.teavm.jso.JSFunctor
import org.teavm.jso.JSObject
import playground.Pglite

/** Collects the warnings and errors the generator logs. */
private class CollectingLogger : LegacyAbstractLogger() {
    val messages = mutableListOf<Pair<Level, String>>()

    override fun getFullyQualifiedCallerName(): String? = null
    override fun isTraceEnabled() = false
    override fun isDebugEnabled() = false
    override fun isInfoEnabled() = false
    override fun isWarnEnabled() = true
    override fun isErrorEnabled() = true

    override fun handleNormalizedLoggingCall(
        level: Level, marker: Marker?, messagePattern: String?, arguments: Array<out Any?>?, throwable: Throwable?,
    ) {
        val message = MessageFormatter.basicArrayFormat(messagePattern, arguments).trim()
        if (message.isNotEmpty() && (level == Level.WARN || level == Level.ERROR)) messages += level to message
    }
}

/**
 * The generator options of the playground page, as JSON; each maps to a call of the `pgen {}` DSL, and what is
 * missing keeps the DSL default:
 * ```
 * {"packageName", "connectionType": "JDBC" | "R2DBC", "uuidType": "KOTLIN" | "JAVA",
 *  "db": {"name", "schemas": [schema], "tables": [{"schema", "table"}],
 *         "typeMappings": [{"sqlType", "clazz", "parseFunction"?}],
 *         "enumMappings": [{"sqlType", "clazz"}],
 *         "typeOverwrites": [{"sqlColumn", "clazz", "parseFunction"?}],
 *         "columnTypeMappings": [{"sqlType", "columnTypeClass", "valueClass"}]}}
 * ```
 */
private class Options(private val json: JsonObject) {
    private fun JsonObject.obj(name: String) = get(name) as? JsonObject ?: JsonObject(emptyMap())
    private fun JsonObject.list(name: String) = (get(name) as? JsonArray)?.map { it.jsonObject }.orEmpty()
    private fun JsonObject.strings(name: String) =
        (get(name) as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()

    private fun JsonObject.string(name: String) = (get(name) as? JsonPrimitive)?.contentOrNull

    /** An optional argument: missing or blank is `null`. */
    private fun JsonObject.optional(name: String) = string(name)?.takeIf(String::isNotBlank)

    /** The body of the `pgen {}` block. */
    fun configure(builder: ConfigBuilder) = with(builder) {
        packageName(json.string("packageName") ?: "com.example.generated")
        when (json.string("connectionType")) {
            "R2DBC" -> setConnectionTypeR2dbc()
            else -> setConnectionTypeJdbc()
        }
        when (json.string("uuidType")) {
            "JAVA" -> useJavaUuidType()
            else -> useKotlinUuidType()
        }
        val db = json.obj("db")
        addDb(db.string("name") ?: "base") {
            val schemas = db.strings("schemas").filter(String::isNotBlank)
            val tables = db.list("tables")
            tableFilter {
                schemas.forEach { addSchema(it) }
                tables.forEach { addTable(schema = it.string("schema").orEmpty(), table = it.string("table").orEmpty()) }
            }
            val typeMappings = db.list("typeMappings")
            if (typeMappings.isNotEmpty()) typeMappings {
                typeMappings.forEach {
                    add(it.string("sqlType").orEmpty(), clazz = it.string("clazz").orEmpty(),
                        parseFunction = it.optional("parseFunction"))
                }
            }
            val enumMappings = db.list("enumMappings")
            if (enumMappings.isNotEmpty()) enumMappings {
                enumMappings.forEach { add(sqlType = it.string("sqlType").orEmpty(), clazz = it.string("clazz").orEmpty()) }
            }
            val typeOverwrites = db.list("typeOverwrites")
            if (typeOverwrites.isNotEmpty()) typeOverwrites {
                typeOverwrites.forEach {
                    add(it.string("sqlColumn").orEmpty(), clazz = it.string("clazz").orEmpty(),
                        parseFunction = it.optional("parseFunction"))
                }
            }
            val columnTypeMappings = db.list("columnTypeMappings")
            if (columnTypeMappings.isNotEmpty()) columnTypeMappings {
                columnTypeMappings.forEach {
                    add(
                        sqlType = it.string("sqlType").orEmpty(),
                        columnTypeClass = it.string("columnTypeClass").orEmpty(),
                        valueClass = it.string("valueClass").orEmpty(),
                    )
                }
            }
        }
    }

    companion object {
        fun parse(text: String) = Options(Json.parseToJsonElement(text.ifBlank { "{}" }).jsonObject)
    }
}

/** The database of the page: PGlite, see [Pglite]. */
private object PgliteDatabase : PlaygroundEntry.Database {
    override fun execute(sql: String) {
        Pglite.sql("exec", sql)
    }

    override fun query(sql: String): List<Map<String, Any?>> =
        Json.parseToJsonElement(Pglite.sql("query", sql)).jsonArray.map { row ->
            row.jsonObject.mapValues { (_, value) -> value.toValue() }
        }

    /** `null`, the text of a value, or the list of an array's elements. */
    private fun JsonElement.toValue(): Any? = when (this) {
        is JsonNull -> null
        is JsonPrimitive -> content
        is JsonArray -> map { it.toValue() }
        is JsonObject -> toString()
    }
}

@JSFunctor
interface ResultCallback : JSObject {
    fun call(result: String)
}

/** `{"spec": text?, "files": {path: content}, "messages": [{level, text}], "error": text?}` as JSON. */
private fun result(spec: String?, files: Map<String, String>, logger: CollectingLogger, error: String?) =
    buildJsonObject {
        put("spec", JsonPrimitive(spec))
        putJsonObject("files") { files.forEach { (path, content) -> put(path, content) } }
        putJsonArray("messages") {
            logger.messages.forEach { (level, text) ->
                add(buildJsonObject { put("level", level.name); put("text", text) })
            }
        }
        put("error", JsonPrimitive(error))
    }.toString()

private fun Throwable.text() = message ?: this::class.simpleName ?: "error"

/**
 * Extracts the spec from the schema the page created in PGlite, with the named [statements], and generates its code
 * with the [options] of the page (see [Options]). Calls [callback] with the [result]: the generator runs on a TeaVM
 * thread of its own, which waits for PGlite's answers.
 */
@JSExport
fun generate(statements: String, options: String, callback: ResultCallback) {
    Thread {
        val logger = CollectingLogger()
        val result = try {
            val opts = Options.parse(options)
            val spec = PlaygroundEntry.extractSpec(
                database = PgliteDatabase,
                statements = statements,
                configure = { opts.configure(this) },
            )
            // the spec also when its code can't be generated
            generateFromSpec(spec, opts, logger)
        } catch (e: Throwable) {
            result(spec = null, files = emptyMap(), logger = logger, error = e.text())
        }
        callback.call(result)
    }.start()
}

/** Generates the code of a spec given as text (`pgen-spec.json`), without a database; see [generate]. */
@JSExport
fun generateFromSpec(spec: String, options: String): String {
    val logger = CollectingLogger()
    return try {
        generateFromSpec(spec, Options.parse(options), logger)
    } catch (e: Throwable) {
        result(spec = spec, files = emptyMap(), logger = logger, error = e.text())
    }
}

private fun generateFromSpec(spec: String, options: Options, logger: CollectingLogger): String = try {
    val files = PlaygroundEntry.generateFromSpec(spec = spec, logger = logger, configure = { options.configure(this) })
    result(spec = spec, files = files, logger = logger, error = null)
} catch (e: Throwable) {
    result(spec = spec, files = emptyMap(), logger = logger, error = e.text())
}

fun main(args: Array<String>) {
    // For tests from the command line: generate the code of the spec of the first argument and print the files.
    val spec = args.firstOrNull() ?: return
    println(generateFromSpec(spec, args.getOrElse(1) { "{}" }))
}
