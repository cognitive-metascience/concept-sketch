# GitHub Actions Workflows

## `ci.yml` — Build & Unit Tests

Triggers on every push and pull request targeting `main`.

### What it does

| Step | Command |
|------|---------|
| Set up Java 21 (Temurin) | `actions/setup-java@v4` |
| Restore/save Maven cache | `actions/cache@v4` (key: pom.xml hash) |
| Compile | `mvn compile` |
| Unit tests (no integration) | `mvn test -DexcludedGroups=integration` |

---

### Why integration tests are excluded in CI

Tests tagged `@Tag("integration")` (e.g. `BlackLabIntegrationTest`,
`BlackLabQueryExecutorIntegrationTest`, `BlackLabBcqlConcordanceTest`) query a
pre-indexed corpus.  The index path is supplied via the environment variable:

```
CONCEPT_SKETCH_TEST_INDEX=/path/to/corpus/index
```

A corpus index is a large binary artefact (~hundreds of MB) that cannot be
provisioned in a standard GitHub Actions runner.  These tests are therefore
excluded with `-DexcludedGroups=integration`.

---

### Running the full suite locally

```bash
# Point to your corpus index
export CONCEPT_SKETCH_TEST_INDEX=/path/to/corpus/index

# Run everything (unit + integration)
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 mvn test

# Run unit tests only (same as CI)
mvn test -DexcludedGroups=integration
```
