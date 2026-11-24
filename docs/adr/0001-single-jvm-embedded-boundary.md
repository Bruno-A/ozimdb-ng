# Single-JVM Embedded Boundary

The MVP supports one JVM owning a database directory at a time, enforced with an OS file lock plus an in-process lock. Multi-process writers, client-server access, and network protocols are excluded because SWMR and crash-safety guarantees are defined within one embedded JVM; broader ownership semantics would be a separate database generation.
