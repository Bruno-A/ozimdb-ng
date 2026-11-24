# Gradle and JPMS Module Boundaries

The project uses Gradle Kotlin DSL, targets Java 17 with `--release 17`, and separates API, schema, storage, query, history, crypto, CLI, and test-support modules. Dependencies flow toward the API contract so implementation details stay encapsulated and the public surface remains free of storage or framework coupling.
