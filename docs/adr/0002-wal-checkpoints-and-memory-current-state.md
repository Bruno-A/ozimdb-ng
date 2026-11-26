# WAL, Checkpoints, and Memory-Resident Current State

Durable state is an append-only segmented mutation log plus immutable full checkpoints, while live objects and indexes remain memory-resident and indexes are rebuilt on recovery when executable semantics are available, with structurally valid definitions retained as internally pending otherwise. This favors deterministic ACID behavior, bounded current-state recovery, and complete historical retention over disk-backed index complexity; datasets larger than JVM heap and destructive log compaction are explicitly deferred.
