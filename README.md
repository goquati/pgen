# pgen – PostgreSQL Schema → Kotlin Exposed/R2DBC Code Generator

[![Check](https://github.com/goquati/pgen/actions/workflows/check.yml/badge.svg)](https://github.com/goquati/pgen/actions/workflows/check.yml)
[![Gradle Plugin Portal](https://img.shields.io/gradle-plugin-portal/v/de.quati.pgen)](https://plugins.gradle.org/plugin/de.quati.pgen)
[![Maven Central](https://img.shields.io/maven-central/v/de.quati.pgen/core)](https://central.sonatype.com/namespace/de.quati.pgen)
[![License: MIT](https://img.shields.io/badge/License-MIT-blue.svg)](LICENSE)
[![Playground](https://img.shields.io/badge/try_it-playground-336791)](https://playground.pgen.quati.de)

Build type-safe Kotlin data access from your PostgreSQL schema with a single Gradle plugin.

pgen connects to a PostgreSQL database, introspects the schema, writes a stable JSON specification, and generates Kotlin
sources for JetBrains Exposed with JDBC or R2DBC. Use it locally against a real DB, then regenerate deterministically
from the checked-in spec in CI — no database required there.

**Try it in the browser: [playground.pgen.quati.de](https://playground.pgen.quati.de).** Write a schema and named
queries, set the generator options in a `pgen {}` block, and see the spec and the generated Kotlin. PostgreSQL runs in
the browser as [PGlite](https://pglite.dev), so the SQL never leaves your machine; *Copy* gives the configuration for
your `build.gradle.kts`.

---

## ✨ Highlights

- Schema-first workflow: DB → `pgen-spec.json` → Kotlin
- Deterministic CI builds: generate from spec only (no DB)
- JDBC and R2DBC support
- Optional Flyway migrations before extraction
- Custom mappings for Postgres ENUMs, domains, and user-defined types
- Type overwrites for custom Kotlin wrappers/value classes
- Multiple databases per project supported

---

## ✅ Requirements

- JDK 21+
- Gradle 8+
- PostgreSQL

---

## 🚀 Quick Start

A complete project for one database, with Flyway and R2DBC. For JDBC, change the build file as noted
there; the [JDBC example](example/jdbc/src/main/kotlin/de/quati/pgen/example/jdbc/Main.kt) shows the matching code.

### 1) Configure the build

`build.gradle.kts`:

```kotlin
plugins {
    kotlin("jvm") version "2.4.21"
    id("de.quati.pgen") version "0.53.0"
}

repositories { mavenCentral() }

dependencies {
    implementation("de.quati.pgen:r2dbc:0.53.0") // JDBC: de.quati.pgen:jdbc

    val exposedVersion = "1.6.1"
    implementation("org.jetbrains.exposed:exposed-core:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-json:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-kotlin-datetime:$exposedVersion")
    implementation("org.jetbrains.exposed:exposed-r2dbc:$exposedVersion") // JDBC: exposed-jdbc

    implementation("de.quati:kotlin-util:2.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.13.0")
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        optIn.add("kotlin.time.ExperimentalTime")
        optIn.add("kotlin.uuid.ExperimentalUuidApi")
    }
}

pgen {
    addDb("base") {
        connection {
            url("jdbc:postgresql://localhost:5432/postgres")
            user("postgres")
            password("postgres")
        }
        flyway { migrationDirectory("$projectDir/src/main/resources/db/migration") } // optional
        tableFilter { addSchemas("public") }
    }
    packageName("com.example.generated")
    specFilePath("$projectDir/src/main/resources/pgen-spec.json")
    setConnectionTypeR2dbc() // or setConnectionTypeJdbc()
}
```

### 2) Write the schema

`src/main/resources/db/migration/V01__init.sql`:

```sql
create table public.users
(
    id         uuid primary key     default gen_random_uuid(),
    username   text        not null unique,
    created_at timestamptz not null default now()
);
```

### 3) Generate the spec and the code

```bash
./gradlew pgenGenerateSpec      # migrate the DB with Flyway, then write pgen-spec.json
./gradlew pgenGenerateCode      # generate Kotlin from the spec
```

The generated code goes to `build/generated/sources/pgen`, which the plugin adds to the source set. Compiling the
project runs `pgenGenerateCode` on its own, so after a schema change only `pgenGenerateSpec` is needed.

Commit the spec: the code is fully reproducible from it, so CI needs no database.

### 4) Use the generated code

`src/main/kotlin/Main.kt`:

```kotlin
import com.example.generated.db.base.public.Users
import de.quati.kotlin.util.Option
import de.quati.pgen.r2dbc.util.r2dbcDatabasePooled
import de.quati.pgen.r2dbc.util.suspendTransaction
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll

suspend fun main() {
    val database = r2dbcDatabasePooled {
        url("jdbc:postgresql://localhost:5432/postgres")
        username("postgres")
        password("postgres")
    }
    val newUser = Users.CreateEntity(
        id = Option.Undefined, // leave it to the default of the database
        username = "alice",
        createdAt = Option.Undefined,
    )
    val users: List<Users.Entity> = database.suspendTransaction {
        Users.insert { newUser applyTo it }
        Users.selectAll().map(Users.Entity::create).toList()
    }
    println(users)
}
```

---

## 🧩 Gradle tasks

| Task                  | Description                                                                   |
|-----------------------|-------------------------------------------------------------------------------|
| `pgenGenerateSpec`    | Connects to PostgreSQL, introspects schema, and generates the JSON spec file. |
| `pgenGenerateCode`    | Generates Kotlin code from the spec only. No DB required.                     |

---

## 📂 Project structure (example layout)

```
src/
  main/
    kotlin/                              ← your code
    resources/
      pgen-spec.json                     ← generated schema spec, committed
      db/migration/                      ← Flyway migrations
build/
  generated/sources/pgen/                ← generated Kotlin, not committed
```

---

## ⚙️ Configuration overview

Key configuration blocks inside `pgen { … }`. In the [playground](https://playground.pgen.quati.de) you can try them
on your schema and copy the resulting block.

- `addDb("name") { … }`, once per database
    - `connection { url("…"); user("…"); password("…") }`: only used by `pgenGenerateSpec`
    - `flyway { migrationDirectory("…") }` (optional)
    - `tableFilter { … }`: the tables to generate code for, plus the ones their foreign keys point to
        - `addSchemas("public", …)` for all tables of a schema
        - `addTable(schema = "public", table = "users")` for a single table
    - `statements { addScript("queries.sql") }`: generates functions from [named SQL queries](tests/statements/foo.sql)
    - `typeMappings { add("schema.domain", clazz = "com.example.Email") }`
        - also maps postgres types pgen does not support natively (e.g. `pg_catalog.name`); their values are read
          and written via the text representation: `add("pg_catalog.name", clazz = "kotlin.String")`, or a value
          class wrapping a `String`
    - `enumMappings { add(sqlType = "schema.enum", clazz = "com.example.Role") }`
    - `typeOverwrites { add("schema.table.column", clazz = "…", parseFunction = "…") }`
    - `columnTypeMappings { add(sqlType = "…", columnTypeClass = "…", valueClass = "…") }`: uses your own Exposed
      column type for a postgres type
- `packageName("…")`: the package of the generated code
- `specFilePath("…")`: the JSON spec
- `setConnectionTypeJdbc()` (default) or `setConnectionTypeR2dbc()`
- `useKotlinUuidType()` (default) or `useJavaUuidType()`

See the example modules ([R2DBC](example/r2dbc/build.gradle.kts) and [JDBC](example/jdbc/build.gradle.kts)) for full, working configurations.

---

## 🧪 Examples

- JDBC example: [example/jdbc](example/jdbc)
    - How to run: see [example/jdbc/README.md](example/jdbc/README.md)
- R2DBC example: [example/r2dbc](example/r2dbc)
    - How to run: see [example/r2dbc/README.md](example/r2dbc/README.md)
- Realtime example: [example/realtime](example/realtime), listens to changes in the database (WAL events)
    - How to run: see [example/realtime/README.md](example/realtime/README.md)

All of them use the plugin to generate the sources, then run a tiny program against the DB.

---

## 📘 What gets generated?

The generator produces:

- Exposed `Table` objects (`Users`, `Orders`, …)
- `Entity` data classes
- `CreateEntity` and `UpdateEntity` models for inserts/updates
    - columns with a default or `GENERATED BY DEFAULT AS IDENTITY` are optional in `CreateEntity`
    - `GENERATED ALWAYS` columns (identity or computed) are in neither of them, since PostgreSQL rejects a value
- `Enum`, `Composite` and `Domain` types
- Constraint objects to detect DB errors
- Helper extensions such as `deleteSingle`, `updateSingle`, etc.

---

## 📄 License

This project is licensed under the [MIT License](LICENSE).
