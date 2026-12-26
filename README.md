# PEEL 🍌

**P**rintable, **E**xtendable **E**xpression **L**anguage

PEEL is an expression language with the goal to provide a language, that is easy and safe to integrate into applications
while the
calculations are easily printable.

*Printable*: The result of the calculation is not a single value, but the whole execution trace. This can be used to
*Extendable*: The language / runtime can easily be adjusted for the use case. Rounding-Modes can be set and further
functions easily provided.

### Example Use Case

An example use case would be an expert-system, where domain experts can implement snippets of business logic themselves,
while the system provides access to data or "pre-built" logic implemented in another language.
The output of the calculation is a structured "calculation-sheet", that experts can use to verify or can be printed
to documents for customers or regulators.


### Language Features

* Dynamic Typing
* First-Class Functions and Closures
* Access to objects provided by the runtime

## Current Status

**MVP in Development** - Implementing core language features (Epics 1-6):

- ✅ Basic expressions and operators
- ✅ Variables and assignments
- ✅ Control flow (if/else, loops)
- ✅ Lexical scoping
- ✅ First-class functions
- ✅ Extensible runtime architecture
- ✅ JSON output format

See [`docs/product/`](docs/product/) for detailed epic planning.

## Getting Started

### Command-line tool

For a tagged version with CLI assets, download `peel-cli-<version>.zip`
from [GitHub Releases](https://github.com/flo-gehring/peel/releases).
The accompanying `.zip.sha256` file contains the archive checksum.
Extract the ZIP and use `bin/peel` on Linux or macOS and `bin/peel.bat`
on Windows. The launcher requires Java 22 or later on your PATH or in
`JAVA_HOME`.

For example, save `amount * 1.19;` as `tax.peel` and
`{"amount": 100}` as `inputs.json`:

```bash
./bin/peel analyze tax.peel --input amount --json
./bin/peel run tax.peel --bindings inputs.json --json
./bin/peel run tax.peel --bindings inputs.json --trace --json
./bin/peel symbols --json
./bin/peel blocks tax.peel --json
```

`analyze` checks source without executing it. Repeat `--input` for each
externally provided variable. Diagnostic ranges use zero-based UTF-16
offsets with an exclusive end. `run` uses the Core standard runtime and
limits evaluation time to 5 seconds and execution to 100,000 steps. It
expects bindings as a JSON object and uses empty bindings when the option
is omitted. Decimal results use the Core trace representation, which
encodes their exact value as a string.

With `--json`, standard output contains a single JSON object. The
`analyze` response contains `diagnostics`, `symbols`, `scopes` and
`occurrences`. The `run` response contains `result`, with `trace` added
on request. The discovery commands return `symbols` and `blocks`
respectively. Command failures outside the analysis report use an
`error` object with `code` and `message`.

| Exit code | Meaning |
| --- | --- |
| `0` | Success. Analysis warnings can be present. |
| `1` | Analysis errors, a script error, or an execution limit. |
| `2` | Invalid arguments, invalid bindings, or an unreadable input file. |

Build the distribution from source with `./gradlew :cli:distZip` (or
`gradlew.bat :cli:distZip` on Windows). The ZIP appears in
`cli/build/distributions/`. Run `./gradlew :cli:test` to test the CLI.

### Build & Run

```bash
# Build the project
./gradlew build

# Run tests
./gradlew test
```

## Requirements

- **Java 22** - Uses modern pattern matching and sealed types
- **Gradle** - Build system
- **ANTLR 4** - Parser generator

## Roadmap

**Version 0.1 (MVP)** - Core language features

- Complete programming language (branching, loops, functions)
- Lexical scoping with closures
- Extensible runtime
- JSON output format

**Version 0.2** - Performance & Usability

- Compiled programs (parse once, evaluate many times)
- Standard library (math, string, collection functions)
- REPL for interactive development

**Version 0.3** - Integration

- REST API for evaluation
- HTML output formatter
- Partial evaluation on errors (debugging)


