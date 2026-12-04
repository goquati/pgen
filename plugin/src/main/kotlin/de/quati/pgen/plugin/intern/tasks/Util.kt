package de.quati.pgen.plugin.intern.tasks

import de.quati.pgen.plugin.intern.model.config.Config
import de.quati.pgen.plugin.intern.model.spec.PgenSpec
import de.quati.pgen.plugin.intern.codegen.CodeGenContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json

private val kotlinJsonMapper
    get() = Json {
        encodeDefaults = false
        prettyPrint = true
        @OptIn(ExperimentalSerializationApi::class)
        prettyPrintIndent = "  "
    }

internal fun PgenSpec.encodeToYaml(): String {
    val jsonStr = kotlinJsonMapper.encodeToString(this)
    return jsonStr
}

internal fun decodePgenSpec(text: String): PgenSpec = kotlinJsonMapper.decodeFromString<PgenSpec>(text)

internal fun Config.forEachCodeGenContext(spec: PgenSpec, block: CodeGenContext.() -> Unit) {
    codeGenContextSequence(spec).forEach { codeGenContext ->
        codeGenContext.block()
    }
}

internal fun Config.codeGenContextSequence(spec: PgenSpec): Sequence<CodeGenContext> {
    val configDbs = this.dbConfigs.associateBy { it.dbName }
    val specDbs = spec.databases.associateBy { it.name }
    require(configDbs.keys == specDbs.keys) {
        "Config and spec databases must have the same keys, $configDbs != $specDbs"
    }
    val globalConfig = toGlobalConfig()
    return configDbs.entries.asSequence().map { (dbName, dbConfig) ->
        val dbSpec = specDbs[dbName] ?: error("DB '$dbName' not found in spec")
        CodeGenContext(
            globalConfig = globalConfig,
            dbConfig = dbConfig,
            dbSpec = dbSpec,
            oas = this.oas,
        )
    }
}
