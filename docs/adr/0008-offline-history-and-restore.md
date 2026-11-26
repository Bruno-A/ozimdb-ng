# Offline History, Export, and Restore

Offline time travel must remain useful when historical Java classes are unavailable, while restore must not propagate corrupted history or imply cryptographic continuity that it does not have. OZimDB therefore requires a quiescent source and complete full-history verification before reconstruction, export, or restore; resolves exact transaction or at-or-before timestamp targets; and exports one Historical State as canonical, self-describing JSON.

Restore is a **State Restore**, not a History Clone: it creates a new database identity and fresh transaction history while preserving live OIDs, the OID and index high-water marks, and the catalog state visible at the selected target. Semantically available indexes are rebuilt; custom-tokenizer or migration-dependent definitions remain pending rather than silently substituting semantics. The source is verified before any destination work, and the new database is built in a forced sibling staging directory and published atomically into an absent or empty destination. Exported JSON is an audit/interchange artifact, not a restore authority.

## Consequences

- Offline operations cannot inspect a live source and require the complete historical verification-key set in signed mode.
- A restored database does not inherit source Transaction IDs, signatures, or Chain Head; source provenance is returned to the caller rather than embedded in the new history.
- History Clone and JSON-based restore are deliberately outside the MVP.
- The exact Java API, canonical JSON grammar, key-file format, failure model, and CLI contract are recorded in [Offline History Contract](../../.scratch/ozimdb-mvp/issues/10-offline-history-contract.md).
