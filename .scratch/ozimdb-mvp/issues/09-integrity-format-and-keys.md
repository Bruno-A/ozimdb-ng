# Integrity Format and Keys

Type: grilling
Status: resolved
Blocked by: 03

## Question

What exact canonical byte encoding, genesis value, hash-chain rules, Ed25519 signature placement, key identifiers, public-key fingerprints, checkpoint signing, and verification-report format should implement the three integrity modes?

## Answer

Version 1 defines a database-bound SHA-256 commit chain, optional pure Ed25519 signatures, externally managed key identities, signed publication anchors, and a deterministic verification report. All integers are big-endian and all binary layouts follow the global rules in [Storage Format Contract](04-storage-format-contract.md).

### Trust and key configuration

- Integrity mode is fixed at database creation. `NONE` and `HASH_CHAIN` require no keys; `SIGNED_HASH_CHAIN` uses externally trusted public keys and, for write access, one externally supplied private signing key.
- Private and public key material is never persisted inside the database directory. A provider interface may accept explicit key material or read a Java KeyStore, but provider names, KeyStore types, aliases, and Java implementation classes are not storage-format data.
- Signed-mode open requires at least one trusted verification key. Write access requires exactly one active signer. Read-only and offline use never require a private key.
- Callers performing a normal signed-mode open supply the verification keys needed for the recovery path being validated. Explicit full-history verification and restore require every historical signing key.
- Verification may be given an optional expected Database UUID. A mismatch is `INVALID`; without an expected UUID, verification authenticates records under the trusted keys but does not prove that the directory is the originally intended database.
- A Key ID is opaque strict UTF-8, length-prefixed with `u32`, and between 1 and 128 bytes. Matching uses exact bytes with no case folding or Unicode normalization.
- A public-key fingerprint is the raw 32-byte value:

  ```text
  SHA-256(
    "OZimDB/PublicKeyFingerprint/v1\0"
    || algorithm_id_u16
    || raw_ed25519_public_key[32]
  )
  ```

  Algorithm ID `1` means Ed25519.
- Duplicate Key IDs, duplicate fingerprints under different Key IDs, and configured Key ID/fingerprint mismatches fail closed.
- Within one database history, a Key ID is permanently bound to one fingerprint. Reuse of a Key ID for a different key is `INVALID`.
- The active signer may change between opens. Historical signer keys remain in the external verification set, new commits use the newly configured signer, and checkpoints/manifests use the signer active at publication. No automatic rotation occurs.

### Algorithms and domain separation

- Algorithm ID `1` is SHA-256 for chain heads and digests.
- Algorithm ID `1` is pure Ed25519 for signatures. `SHA256withEd25519` is not used.
- Domain-separating literals are exact ASCII bytes followed by one `00` terminator. `||` means byte concatenation with no implicit length or padding.
- Signed mode fails closed if Ed25519 or the required runtime capability is unavailable. It never downgrades to `HASH_CHAIN` or `NONE`.

### Hash-chain rules

`NONE` stores 32 zero bytes in the manifest `chain_head` field and has no commit integrity extension. The other modes use:

```text
genesis_hash =
  SHA-256(
    "OZimDB/HashChainGenesis/v1\0"
    || database_uuid[16]
  )
```

For committed transaction `i`:

```text
chain_head_i =
  SHA-256(
    "OZimDB/ChainHead/v1\0"
    || database_uuid[16]
    || format_major_u8
    || format_minor_u8
    || transaction_id_u64
    || epoch_seconds_i64
    || nanoseconds_u32
    || mutation_count_u32
    || mutation_digest[32]
    || previous_chain_head[32]
  )
```

- The first commit uses `genesis_hash` as its previous head.
- Abort records do not advance the chain.
- Segment boundaries do not create a new chain; one chain continues across every segment.
- Checkpoints do not advance the chain. A checkpoint at transaction `N` corresponds to the chain head after commit `N`.
- The genesis checkpoint at transaction `0` corresponds to `genesis_hash`.

### Commit integrity extension

The commit record's `integrity_length` and `integrity_bytes` use these exact layouts.

`NONE`:

```text
empty
```

`HASH_CHAIN` and `SIGNED_HASH_CHAIN`:

```text
extension_major u8 = 1
extension_minor u8 = 0
chain_algorithm_id u16 = 1
flags u16 = 0
previous_chain_head[32]
chain_head[32]
```

`SIGNED_HASH_CHAIN` additionally appends:

```text
envelope_major u8 = 1
envelope_minor u8 = 0
signature_algorithm_id u16 = 1
key_id_length u32
key_id[key_id_length]
public_key_fingerprint[32]
signature_length u32 = 64
signature[64]
```

- The hash-mode extension is exactly 70 bytes.
- The signed-mode extension is exactly `178 + key_id_length` bytes.
- Flags are zero, versions are exactly `1.0`, algorithm IDs are exactly `1`, Key IDs are 1–128 bytes, signatures are exactly 64 bytes, and trailing bytes are forbidden.
- Unknown extension or envelope versions, algorithms, modes, or malformed lengths fail closed.

The pure Ed25519 commit signature covers:

```text
"OZimDB/CommitSignature/v1\0"
|| database_uuid[16]
|| transaction_id_u64
|| chain_head[32]
|| key_id_length_u32
|| key_id
|| public_key_fingerprint[32]
```

The signature is stored raw in the envelope. The envelope's key metadata is bound by the signature rather than treated as a trust root.

### Checkpoint and manifest signatures

The same Signature Envelope layout is stored in checkpoint and manifest `signature_bytes`. Their outer `signature_length` fields count the complete envelope, not only the raw 64-byte signature. Outside signed mode, both lengths are zero.

Checkpoint signature preimage:

```text
"OZimDB/CheckpointSignature/v1\0"
|| exact checkpoint bytes from offset 0 through the trailing sha256[32]
|| key_id_length_u32
|| key_id
|| public_key_fingerprint[32]
```

The signed checkpoint prefix length is `112 + content_length + 32` bytes in version 1, covering the fixed header through the checkpoint SHA-256. The checkpoint signature authenticates the header, ordered content blocks, their CRCs, and the checkpoint SHA-256.

Manifest signature preimage:

```text
"OZimDB/ManifestSignature/v1\0"
|| exact manifest bytes from offset 0 through chain_head[32]
|| key_id_length_u32
|| key_id
|| public_key_fingerprint[32]
```

The signed manifest prefix is exactly 148 bytes in version 1, ending after `chain_head` and excluding the header CRC and signature fields. The manifest signature binds the database identity, publication metadata, checkpoint length and SHA-256, and chain head.

Both signatures are mandatory in signed mode, including for the genesis checkpoint and initial manifest. The checkpoint signature authenticates snapshot content; the manifest signature binds that snapshot to the committed chain. Signature envelopes remain outside their respective signed byte ranges.

### Verification scope and order

- Normal database open validates configuration, the authoritative manifest, the referenced checkpoint, and the committed recovery path through the current head. It does not certify older retained history.
- Explicit `verify` and `restore` validate complete mutation history from genesis. Signed full-history verification requires every historical signing key.
- BEGIN and ABORT are CRC32C-protected but not individually signed or chain-bound; signed checkpoints anchor allocator high-water at publication. Authenticity of aborted-ID consumption between anchors is outside the MVP integrity claim.
- Full verification stops at the first failure in this order:
  1. Configuration and crypto availability.
  2. `MANIFEST` structure, CRC, signature, and optional expected Database UUID.
  3. Referenced checkpoint structure, CRCs, SHA-256, signature, counts, high-water marks, and manifest binding.
  4. Mutation segments by ascending sequence and records by byte offset.
  5. Each transaction's `TRANSACTION_BEGIN`, mutation records, and exactly one terminal `COMMIT` or `ABORT`; commit digest, chain link, and signature where applicable.
  6. Reconstructed chain-head comparison with the manifest after reaching the checkpoint transaction.
  7. Remaining committed records through the current head.
- A short incomplete uncommitted record at the final active EOF is a recoverable crash tail and produces a warning, not a failure.
- `LOCK` inconsistencies produce warnings because the live OS lease, not lock-file metadata, is authoritative.
- Complete valid final checkpoint generations whose names were directory-synced are retained as eligible Offline History candidates and listed even when no longer Manifest-referenced. Temporary files and invalid/ineligible finals are ignored and do not affect normal-open validity.
- Missing required artifacts are `INVALID`. Environmental read or provider failures are `UNVERIFIABLE`.
- The first failure stops subsequent verification and counting.

### Verification outcomes

- `VALID`: every applicable check passed. In `HASH_CHAIN`, this means internal consistency only and authenticity is `NOT_PROVIDED`. In `SIGNED_HASH_CHAIN`, every applicable signature verified against the trusted key set and authenticity is `VERIFIED`.
- `INVALID`: a check definitively failed, including corruption, digest/chain/signature mismatch, missing required signatures, untrusted keys, Key ID/fingerprint conflicts, or an expected Database UUID mismatch.
- `UNVERIFIABLE`: verification could not be performed because of missing trust configuration, invalid key configuration, unavailable crypto, or an environmental I/O failure.
- `NONE` and `HASH_CHAIN` reports always have authenticity `NOT_PROVIDED`. A non-`VALID` report also has authenticity `NOT_PROVIDED`.
- Every outcome except `VALID` produces a nonzero CLI exit code.

### Verification report format

The Java API exposes an immutable report model mirroring the JSON contract. The CLI writes one deterministic UTF-8 JSON document to stdout, sends diagnostics to stderr, and uses the fixed field order below.

```json
{
  "schemaVersion": 1,
  "status": "VALID",
  "authenticity": "NOT_PROVIDED",
  "integrityMode": "HASH_CHAIN",
  "databaseUuid": "123e4567-e89b-12d3-a456-426614174000",
  "checkpointSequence": 1,
  "verifiedThroughTransactionId": 42,
  "chainHead": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
  "counts": {
    "transactions": 42,
    "mutationRecords": 100,
    "segments": 2,
    "checkpoints": 1
  },
  "warnings": [],
  "ignoredUnpublishedCheckpoints": [],
  "firstFailure": null
}
```

- Every field is always present.
- `schemaVersion` is integer `1`.
- `status` is `VALID`, `INVALID`, or `UNVERIFIABLE`.
- `authenticity` is `NOT_PROVIDED` or `VERIFIED`.
- `integrityMode` is `NONE`, `HASH_CHAIN`, `SIGNED_HASH_CHAIN`, or `null` before the manifest can be read.
- `databaseUuid` is canonical lowercase UUID text or `null`.
- `checkpointSequence` is an integer or `null`.
- `verifiedThroughTransactionId` is an integer or `null`. It becomes `0` once genesis state is established, either by the referenced genesis checkpoint or by full-history reconstruction from transaction `0`.
- `chainHead` is 64 lowercase hexadecimal characters or `null`. It is always `null` in `NONE` mode.
- `ignoredUnpublishedCheckpoints` contains sorted database-relative paths.
- Reports contain no free-form messages, timestamps, or durations.

Counts have these meanings:

- `transactions`: fully verified commits, excluding genesis transaction `0`; BEGIN and ABORT do not increment it.
- `mutationRecords`: fully validated mutation records in completed committed or aborted transactions; complete aborted frames retained under [Aborted Transaction ID Durability](21-aborted-transaction-id-durability.md) remain countable.
- `segments`: fully verified segments, including a segment whose only defect is a recoverable short crash tail.
- `checkpoints`: `0` or `1` for the authoritative referenced checkpoint artifact.
- `verifiedThroughTransactionId` advances only after a commit is fully verified. For a referenced checkpoint at transaction `N`, it advances to `N` only after genesis-through-`N` history has been scanned and the reconstructed chain head matches the manifest.
- Warnings appear in deterministic traversal order. The first failure stops all subsequent counting.

Warnings and `firstFailure` use the same structured issue shape:

```json
{
  "code": "CRC_MISMATCH",
  "phase": "RECORD",
  "artifact": "mutations/segment-0000000000000001.log",
  "byteOffset": 54,
  "segmentSequence": 1,
  "recordTypeId": 4,
  "transactionId": 42,
  "checkpointSequence": null,
  "keyId": null,
  "expected": "0123456789abcdef",
  "actual": "fedcba9876543210"
}
```

- `code` is one of the closed version-1 codes below.
- `phase` is `CONFIGURATION`, `MANIFEST`, `CHECKPOINT`, `SEGMENT`, `RECORD`, `COMMIT`, `CHAIN`, or `KEY`.
- `artifact` is a database-relative path or `null`.
- All numeric fields are integers or `null`.
- `keyId` is string text or `null`.
- `expected` and `actual` are canonical text or `null`: lowercase hex for bytes, decimal for integers, canonical lowercase UUIDs, and uppercase enum names.
- `firstFailure` is `null` only for `VALID` reports.

Closed version-1 issue codes:

```text
INVALID
  MISSING_ARTIFACT
  UNSUPPORTED_FORMAT
  UNSUPPORTED_ALGORITHM
  DATABASE_UUID_MISMATCH
  INVALID_FIELD
  INVALID_FRAME
  INVALID_PAYLOAD_VERSION
  CRC_MISMATCH
  DIGEST_MISMATCH
  METADATA_MISMATCH
  SEQUENCE_MISMATCH
  LINK_MISMATCH
  COUNT_MISMATCH
  HIGH_WATER_MISMATCH
  UNKNOWN_CORE_RECORD
  TRANSACTION_BOUNDARY_ERROR
  MISSING_SIGNATURE
  SIGNATURE_MISMATCH
  UNTRUSTED_KEY
  KEY_FINGERPRINT_MISMATCH
  KEY_ID_REUSE
  CHAIN_LINK_MISMATCH
  CHAIN_HEAD_MISMATCH

UNVERIFIABLE
  MISSING_TRUST_CONFIGURATION
  INVALID_KEY_CONFIGURATION
  CRYPTO_UNAVAILABLE
  IO_ERROR

WARNING
  RECOVERABLE_CRASH_TAIL
  LOCK_METADATA_MISMATCH
```

No other issue codes are valid in report schema version 1. Phase and artifact distinguish checks sharing a generic code. New codes require a report schema version change.

### Consequences

- `HASH_CHAIN` detects localized edits and corruption, but an attacker able to rewrite the complete chain can produce internally consistent history. It does not provide cryptographic authenticity.
- `SIGNED_HASH_CHAIN` provides authenticity only under the externally trusted key set and optional Database UUID pinning.
- Full-history verification is deliberately separate from normal open so checkpoint-based recovery is not turned into a complete historical audit on every startup.

Architectural record: [Integrity Format and Key Identity](../../../docs/adr/0012-integrity-format-and-keys.md).
