# Security Policy

## Supported versions

pgen is pre-1.0. Security fixes are made for the latest release only; please upgrade to it before reporting.

## Reporting a vulnerability

Please do **not** report security vulnerabilities through public issues, discussions or pull requests.

Report them privately via GitHub instead: open the
[Security tab](https://github.com/goquati/pgen/security) of this repository and click **Report a vulnerability**.
Please include:

- the affected component (Gradle plugin or runtime library: `core`, `jdbc`, `r2dbc`, `wal`) and version,
- a description of the vulnerability and its impact,
- steps to reproduce it, ideally with a minimal schema and `pgen { … }` configuration.

## What to expect

We aim to acknowledge a report within a week. We will keep you informed about the progress, and once a fix is
released we publish a security advisory, crediting you unless you prefer to stay anonymous.

## Scope

In scope are the Gradle plugin and the runtime libraries in this repository, for example:

- SQL injection or unsafe SQL built by the runtime libraries or the generated code,
- database credentials leaking through logs, the generated spec or generated code.

Vulnerabilities in dependencies (such as Exposed, the PostgreSQL drivers or Flyway) should be reported to the
respective project. If such a vulnerability affects pgen in a specific way, you are welcome to report that here too.
