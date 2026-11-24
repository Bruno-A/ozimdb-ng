# Offline History, Export, and Restore

Offline reconstruction is read-only and combines the newest eligible checkpoint with subsequent committed records; export is deterministic self-describing JSON, and restore requires an empty destination after integrity verification. Restores preserve OIDs by default so graph and audit references remain faithful to the source state.
