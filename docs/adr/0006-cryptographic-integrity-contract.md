# Cryptographic Integrity Contract

Integrity mode is fixed at database creation and ranges from no hashing to SHA-256 hash chaining to per-commit Ed25519 signatures over canonical binary metadata. Keys remain outside the database directory, signed records carry key identity and public-key fingerprint, and checkpoints are checksummed and signed in signed mode so auditability covers both history and durable current state.
