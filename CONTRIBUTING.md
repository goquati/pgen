# Contributing to pgen

Thanks for your interest in contributing! Bug reports, feature requests and pull requests are welcome.

## Reporting issues

Open an issue on [GitHub](https://github.com/goquati/pgen/issues). For a bug, include:

- the smallest SQL schema (or migration excerpt) that shows the problem,
- the `pgen { … }` configuration you use,
- what pgen generates or reports, and what you expected instead,
- the versions of pgen, PostgreSQL, Exposed, Kotlin and Gradle, and whether you use JDBC or R2DBC.

## Repository layout

The repository holds four independent Gradle builds, each with its own wrapper:

| Directory  | Content                                                                                                                                                                                                       |
|------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `plugin/`  | The Gradle plugin (`de.quati.pgen`): Flyway migration, schema introspection, the JSON spec and the Kotlin code generator.                                                                                     |
| `lib/`     | The runtime libraries used by generated code: `shared`, `core`, `jdbc`, `r2dbc` and `wal`.                                                                                                                    |
| `tests/`   | Integration test projects (`jdbc-basic`, `jdbc-wal`, `r2dbc-basic`, `r2dbc-wal`). They apply the plugin and the libraries from source (`includeBuild("../plugin")`, `includeBuild("../lib")`).                |
| `example/` | Standalone example projects (`jdbc`, `r2dbc`, `realtime`) that use the published plugin and libraries.                                                                                                        |

Further documentation for users lives in [`README.md`](README.md) and the READMEs in [`example/`](example).

## Prerequisites

- JDK 21 (the version CI uses). The builds pick their toolchains via the Foojay resolver.
- Docker with Docker Compose. The integration tests start their PostgreSQL databases from
  [`tests/docker-compose.yaml`](tests/docker-compose.yaml).

## Building and testing

```shell
# Plugin: compile
cd plugin && ./gradlew build

# Runtime libraries: compile and run their unit tests
cd lib && ./gradlew build

# Integration tests (starts and stops the databases via Docker)
cd tests && ./gradlew :r2dbc-basic:check :jdbc-basic:check :r2dbc-wal:check :jdbc-wal:check
```

The integration test commands are the same ones the [Check workflow](.github/workflows/check.yml) runs on every pull
request. Each test project's `check` task starts its database profile (`startDb`), applies the Flyway migrations from
`tests/migration/`, generates the spec and the code, runs the tests and stops the database again (`stopDb`). The
ports are configured in [`tests/config`](tests/config).

Since `tests/` builds the plugin and the libraries from source, a change in `plugin/` or `lib/` is picked up there
without publishing anything.

The plugin and the libraries are compiled with `explicitApi()` and `allWarningsAsErrors`, so a new warning fails the
build.

## Writing tests

- **Schema introspection and the spec**: each test project compares its generated `pgen-spec.json` with the expected
  spec in [`tests/specs/`](tests/specs) (`basic.json` or `wal.json`). If your change alters the spec, update the
  expected file and check the diff carefully.
- **Generated code** (does it compile and behave correctly against a real database): extend the migrations in
  `tests/migration/` (`base`, `vector` or `wal`) and write a test in the matching test projects. The `basic` and `wal`
  scenarios exist for both JDBC and R2DBC, so cover both drivers where the change applies to both.
- **Runtime library logic**: add a unit test in the module under `lib/`.

Every bug fix should come with a test that fails without the fix.

## Making changes

- **Breaking changes are fine.** pgen is pre-1.0; when the DSL or the generated code needs to change, change it
  directly instead of keeping deprecated options around. Mark such changes as breaking in the commit message.
- **Keep the docs in sync.** If a change affects users (DSL options, Gradle tasks, generated code), update
  `README.md` and, where relevant, the examples in `example/` in the same pull request.
- Keep pull requests focused on one issue or feature.

## Commits and pull requests

Commit messages and PR titles follow [Conventional Commits](https://www.conventionalcommits.org/):

```
fix: keep column order stable in the generated spec (#123)
feat: support unsupported postgres types via typeMappings (#20)
feat!: rename the connection DSL (#124)
```

- Common types: `feat`, `fix`, `docs`, `refactor`, `ci`, `build`.
- Append `!` after the type for a breaking change.
- Reference the issue the change addresses in parentheses.

In the PR description, link the issue (`Fixes #123`), summarize what changed and why, and mention the tests you
added. Pull requests are squash-merged once the Check workflow passes and the change has been reviewed.

## Releases

Releases are made by the maintainers. Publishing a GitHub release with a tag `X.Y.Z` on `main` runs the
[Publish workflow](.github/workflows/publish.yml): it runs all checks, publishes the libraries to Maven Central and
the plugin to the Gradle Plugin Portal, and updates the version numbers in the README and the examples.

## License

By contributing, you agree that your contributions are licensed under the [MIT License](LICENSE).
