# Storage Format Contract

Type: grilling
Status: resolved
Blocked by: 01, 03

## Question

What exact version-1 binary contract should define mutation-log envelopes, record types, commit bindings, segment headers, transaction and OID encoding, checksums, deterministic payload ordering, checkpoint envelopes, manifests, full-length torn-record handling, aborted transactions spanning sealed segments, and unknown-outcome reconciliation?

## Answer

Version 1 uses a deterministic, big-endian, tightly packed binary format with explicit corruption, commit, abort, checkpoint, and compatibility rules.

### Global encoding

- Magic: `4F 5A 49 4D 44 42 0D 0A` (`OZIMDB\r\n`).
- Format version: unsigned major byte `1`, unsigned minor byte `0`.
- All integers are big-endian.
- Structures are tightly packed in declaration order with no implicit alignment padding.
- Strings and byte blobs use a 32-bit byte-length prefix. Strings use strict UTF-8 without a BOM.
- UUIDs use 16-byte network order.
- Timestamps use signed 64-bit epoch seconds plus unsigned 32-bit nanoseconds. Nanoseconds must be in `0..999,999,999`; invalid values are rejected rather than normalized.
- Integrity modes are `0=NONE`, `1=HASH_CHAIN`, and `2=SIGNED_HASH_CHAIN`.
- Segment and checkpoint sequences start at `1`; previous sequence `0` means genesis.
- Reserved fields are zero. Version-1 flags are zero except record flag bit 0, which marks a safely skippable optional record.
- Segment, checkpoint, OID, and transaction sequence overflow fails closed before wrapping or reuse.

### Directory and file layout

- `LOCK`
- `MANIFEST`
- `mutations/segment-<16-digit-sequence>.log`
- `checkpoints/checkpoint-<16-digit-sequence>.bin`
- Temporary publication files use `.<target>.tmp-<uuid>` in the same directory as the target.

`LOCK` contains magic, major, minor, database UUID, and CRC32C. It is diagnostic metadata only; the live OS lock is the ownership signal.

> Correction (2026-12-07, ticket 05): the field list fixes the exact bytes. `LOCK` is exactly 30 bytes: `magic[8] major u8 minor u8 database_uuid[16] crc32c u32`, tightly packed with no invented flags or header-length field, and the CRC covers the preceding 26 bytes. It is written and forced during creation under the Directory Lease, retained on close and recovery, and never rewritten on reopen.

### Database identity

- Each database has a random 128-bit database UUID.
- The UUID is stored in `LOCK`, `MANIFEST`, segment headers, and checkpoint headers.
- The UUID is incorporated into hash-chain genesis and signed preimages by the integrity-format contract.

### Segment header

Each mutation segment starts with this 56-byte header:

```text
magic[8]
major u8
minor u8
flags u16
header_length u32 = 56
database_uuid[16]
integrity_mode u8
reserved[3]
segment_sequence u64
previous_segment_sequence u64
header_crc32c u32
```

The header CRC covers every preceding byte. Segment sequences are contiguous. The highest contiguous segment is active; all lower segments are logically sealed and immutable without renaming.

> Correction (2026-12-07, ticket 04): the declared total was 54, but the field list sums to 56. The checkpoint (112) and manifest (152) headers use the same `integrity_mode u8` plus `reserved[3]` block and both sum exactly, so the segment total — not the field list — was the defect. Applied in the same change that implemented the format; see the Foundation signature addendum.

### Mutation record envelope

Every mutation record uses:

```text
total_frame_length u32
record_type u16
record_flags u16
transaction_id u64
payload
crc32c u32
```

- `total_frame_length` includes the length field, header, payload, and CRC.
- The minimum frame is 20 bytes.
- CRC32C covers the length field through the payload, excluding the CRC itself.
- Frame lengths are bounded by a configured maximum and checked for overflow before allocation. The binary format does not encode a fixed default maximum.
- Record type IDs are:
  - `1 SCHEMA_DEFINE`
  - `2 INDEX_DEFINE`
  - `3 INDEX_DROP`
  - `4 OBJECT_PUT`
  - `5 OBJECT_DELETE`
  - `6 ABORT`
  - `7 COMMIT`
  - `8 TRANSACTION_BEGIN`
- Every typed payload begins with exact PV1: payload-major `1`, payload-minor `0`, and reserved `u16=0`; trailing payload bytes are forbidden.
- Storage owns framing, fixed outer metadata, lengths, and checksums. Exact schema/value/index-catalog payloads and adapter-version metadata are fixed by [Schema Value Binary Codec and Adapter Metadata](30-schema-value-binary-codec-and-adapter-metadata.md).
- Unknown core record types are fatal. Unknown records are tolerated only when flag bit 0 is set and the format major version is unchanged.

### Transaction ordering and identity

- Every transaction begins with exactly one forced `TRANSACTION_BEGIN` reservation before its ID is exposed or any mutation is written.
- A transaction logs at most one net mutation per OID.
- Metadata order is `SCHEMA_DEFINE` by class ID and schema version, then `INDEX_DROP` by index ID, then `INDEX_DEFINE` by index ID.
- Object mutations follow in ascending OID order.
- Exactly one terminal `COMMIT` or `ABORT` follows the mutation sequence.
- Empty write transactions are rejected after BEGIN and resolved with a forced explicit `ABORT`.
- Transaction IDs are positive 64-bit monotonic values; transaction ID `0` is genesis.
- A durable BEGIN immediately advances allocator transaction high-water without changing Current State; an aborted transaction ID is permanently consumed.
- OIDs are positive 64-bit monotonic values; OID `0` is invalid.
- OID high-water marks advance only for committed identities. OIDs allocated only inside an aborted transaction may be reused because they were never exposed as committed object identities.

### Object record metadata

After the payload-version prefix:

- `OBJECT_PUT` begins with OID `u64`, class ID `u64`, schema version `u32`, and field count `u32`, followed by ascending Field ID/tagged-IRValue pairs that exactly match the retained descriptor.
- `OBJECT_DELETE` carries OID `u64`, class ID `u64`, and last schema version `u32`.

### Transaction begin record

`TRANSACTION_BEGIN` uses core record type `8`, flags `0`, and this payload:

```text
payload_major u8 = 1
payload_minor u8 = 0
reserved u16 = 0
```

The existing envelope carries the reserved transaction ID. BEGIN is 24 bytes and carries no timestamp, mutation count, digest, chain head, or signature. It is excluded from mutation digests and integrity-chain preimages. Its segment is forced before `Session.write()` returns the transaction.

### Commit record

Every commit contains:

```text
payload_major u8
payload_minor u8
reserved u16
epoch_seconds i64
nanoseconds u32
mutation_count u32
mutation_digest[32]
integrity_length u32
integrity_bytes[integrity_length]
```

- The mutation digest is SHA-256 over the exact ordered mutation frames, including each frame's length, type, flags, transaction ID, payload, and CRC.
- The digest is present in every integrity mode.
- `integrity_length` is zero in `NONE` mode.
- Hash-chain and signature fields inside the integrity extension are owned by **Integrity Format and Keys**.
- BEGIN, all mutation records, and the commit record carry the same transaction ID; BEGIN is excluded from the mutation digest.

### Abort record

```text
payload_major u8 = 1
payload_minor u8 = 0
reserved u16 = 0
reason u8
reserved u8
mutation_count u32
mutation_digest[32]
```

- The payload is 42 bytes and the frame is 62 bytes, which is the cost the Milestone Acceptance Gates record.
- Reason `1` is explicit rollback; reason `2` is recovery.
- Abort does not apply mutations, does not advance the hash-chain head, and carries no commit timestamp.
- `mutation_count` and `mutation_digest` cover only complete valid mutation frames after BEGIN, using the COMMIT frame coverage; zero mutations use SHA-256 of empty bytes.
- Every explicit rollback and every unresolved reservation recovery appends and forces one `ABORT` before later transactions are accepted, whether simple or spanning.

> Correction (2026-12-07, ticket 04): the abort block listed `payload_major`, `payload_minor`, then `reason`, which is 40 payload bytes and contradicts both the global `PV1` rule (major, minor, reserved `u16`) and the recorded 42-byte payload / 62-byte frame cost. The `reserved u16 = 0` line of `PV1` is restored above. Applied in the same change that implemented the format; see the Foundation signature addendum.

### Checkpoint format

A checkpoint contains a 112-byte header:

```text
magic[8]
major u8
minor u8
flags u16
header_length u32 = 112
database_uuid[16]
checkpoint_sequence u64
transaction_id u64
epoch_seconds i64
nanoseconds u32
integrity_mode u8
reserved[3]
schema_count u32
index_count u32
object_count u32
oid_high_water u64
index_high_water u64
transaction_high_water u64
content_length u64
header_crc32c u32
```

The header CRC covers every preceding byte. `schema_count` is the total retained descriptor count, `index_count` the total current index-definition count, and `object_count` the total live-object count, independent of checkpoint block count.

Checkpoint content uses blocks:

```text
block_type u16
block_flags u16
block_length u32
payload
crc32c u32
```

- Block length includes the complete block.
- Minimum block length is 12 bytes.
- CRC covers block type through payload.
- Block types are `1=schema`, `2=index definition`, and `3=object`.
- Block payloads use exact PV1 and the resolved schema/value/index-catalog codec.
- Schema blocks contain tagged descriptor/binding/migration-path entries ordered by descriptor ClassId/version, binding ClassId, then path ClassId/source/target. Index blocks are ordered by IndexId; object blocks by ascending OID.
- Blocks are greedily chunked in canonical order while `block_length <= 0xFFFFFFFF`; a single oversized entry fails closed. A type with zero entries emits one empty block. Header counts are total descriptors/definitions/live objects, not block counts.

> Correction (2026-12-07, ticket 05): "empty block" is the 12-byte minimum block. `block_type`, `block_flags = 0`, `block_length = 12`, no payload, and the CRC32C over the first eight bytes. The genesis checkpoint therefore has `content_length = 36` (one empty schema, index-definition, and object block), and a PV1 prefix is not present on a zero-entry block.

The checkpoint trailer is:

```text
sha256[32]
signature_length u32
signature_bytes[signature_length]
```

- SHA-256 covers every preceding byte in the checkpoint file.
- Signature length is zero outside signed mode.
- Signed-mode signature semantics are owned by **Integrity Format and Keys**.
- Checkpoint `transaction_id` identifies the latest committed state; `transaction_high_water` may be greater because of durable BEGIN/ABORT reservations and must be at least `transaction_id`.
- Checkpoint timestamp is frozen at capture and copied exactly into the referencing Manifest.
- Checkpoint sequences strictly increase and may have gaps; the next sequence exceeds every existing final generation and final names are never reused.
- OID high-water mark must be at least the greatest live OID.
- Index high-water mark is the greatest committed IndexId ever defined; it is zero at genesis, never decreases on drop, and prevents committed IndexId reuse.
- Every published checkpoint generation is retained. Complete valid final generations whose names were directory-synced remain eligible for Offline History after full verification, even when no longer Manifest-referenced.
- Recovery ignores temporary files and invalid or otherwise ineligible final artifacts without deleting them automatically.

Database creation publishes a genesis checkpoint at transaction ID `0` and an initial manifest before accepting writes. The final database directory is created only under an existing real parent and the parent is synchronized first; final-path symlinks and unrelated files are rejected. Partial genesis is not automatically resumed without durable creation intent.

### Manifest format

`MANIFEST` contains, in order:

```text
magic[8]
major u8
minor u8
flags u16
header_length u32 = 152
database_uuid[16]
integrity_mode u8
reserved[3]
creation_epoch_seconds i64
creation_nanoseconds u32
checkpoint_sequence u64
transaction_id u64
checkpoint_epoch_seconds i64
checkpoint_nanoseconds u32
checkpoint_length u64
checkpoint_sha256[32]
chain_head[32]
header_crc32c u32
signature_length u32
signature_bytes[signature_length]
```

- Header CRC covers the fixed fields through `chain_head`.
- `MANIFEST` changes only at database creation and checkpoint publication.
- Active segment, allocator transaction high-water mark, OID high-water mark, index high-water mark, and current chain head are derived by scanning the authoritative checkpoint plus mutation log, including valid BEGIN/COMMIT/ABORT and committed INDEX_DEFINE IDs; INDEX_DROP never lowers the index high-water mark.
- Signature length is zero outside signed mode; signed semantics belong to **Integrity Format and Keys**.

> Correction (2026-12-07, ticket 05): `checkpoint_length` is the complete referenced checkpoint file length, including the trailer SHA-256 and any signature envelope. `checkpoint_sha256` is the checkpoint trailer digest, which covers the header and the ordered content blocks.

### Publication and rotation

- Manifest and checkpoint publication uses same-directory temporary files, force before atomic move, directory sync afterward, and no copy/delete fallback.
- A new segment's header and file contents are forced and its directory entry synchronized before any BEGIN, mutation, or commit depends on it.
- Rotation occurs before a record that does not fit the configured segment size.
- A single record larger than the configured segment size may occupy an otherwise empty oversized segment; records are never split.

### Recovery and compatibility

- Recovery requires contiguous segment sequences and valid previous-segment links.
- Gaps, duplicates, unknown core records, duplicate BEGIN/terminals, ABORT/COMMIT without BEGIN, interior unterminated BEGIN, and records after a terminal without a new valid BEGIN are fatal.
- A fully present bad-CRC record is fatal, including BEGIN/COMMIT/ABORT at the tail.
- Only a short incomplete uncommitted record at the final active EOF is a recoverable crash tail, including a partial COMMIT.
- Recovery retains BEGIN and complete valid mutation frames, truncates only partial mutation/COMMIT/ABORT bytes, forces the truncation, and appends one forced recovery ABORT before new appends.
- A complete valid COMMIT or ABORT found during reconciliation is terminal and is not duplicated; valid BEGIN with mutations but no terminal is aborted.
- A partial BEGIN at final EOF is truncated and its never-exposed candidate may be reused; a partial COMMIT/ABORT is truncated and terminally resolved for the same reserved ID.
- Ambiguous force or publication outcomes poison the current handle until close and reopen. Recovery performs read-only classification, eligible mutating repair, and a durability-confirmation pass before writes resume. No special poison record is written, and transaction IDs are not reused before reconciliation.
- A valid commit found during reconciliation is treated as committed even if the caller previously received an error; valid mutations without a commit are aborted.
- A time-travel target before the first commit resolves to the genesis empty Current State at transaction ID `0`.
- Corruption errors identify file, byte offset, record or block type, transaction ID when known, expected value, and actual value.
- Unknown major versions are rejected. Same-major evolution permits only explicitly skippable optional records; breaking changes require a new major version.

Architectural record: [Version 1 Storage Format Contract](../../../docs/adr/0011-version-1-storage-format.md).
