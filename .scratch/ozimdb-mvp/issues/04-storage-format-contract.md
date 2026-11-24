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

### Database identity

- Each database has a random 128-bit database UUID.
- The UUID is stored in `LOCK`, `MANIFEST`, segment headers, and checkpoint headers.
- The UUID is incorporated into hash-chain genesis and signed preimages by the integrity-format contract.

### Segment header

Each mutation segment starts with this 54-byte header:

```text
magic[8]
major u8
minor u8
flags u16
header_length u32 = 54
database_uuid[16]
integrity_mode u8
reserved[3]
segment_sequence u64
previous_segment_sequence u64
header_crc32c u32
```

The header CRC covers every preceding byte. Segment sequences are contiguous. The highest contiguous segment is active; all lower segments are logically sealed and immutable without renaming.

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
- Every typed payload begins with unsigned payload-major and payload-minor bytes.
- Storage owns framing, fixed outer metadata, lengths, and checksums. Schema and query contracts own their versioned typed payload bodies.
- Unknown core record types are fatal. Unknown records are tolerated only when flag bit 0 is set and the format major version is unchanged.

### Transaction ordering and identity

- A transaction logs at most one net mutation per OID.
- Metadata order is `SCHEMA_DEFINE` by class ID and schema version, then `INDEX_DROP` by index ID, then `INDEX_DEFINE` by index ID.
- Object mutations follow in ascending OID order.
- `COMMIT` is last.
- Empty write transactions are rejected.
- Transaction IDs are positive 64-bit monotonic values; transaction ID `0` is genesis.
- An aborted transaction ID is permanently consumed.
- OIDs are positive 64-bit monotonic values; OID `0` is invalid.
- OID high-water marks advance only for committed identities. OIDs allocated only inside an aborted transaction may be reused because they were never exposed as committed object identities.

### Object record metadata

After the payload-version prefix:

- `OBJECT_PUT` begins with OID `u64`, class ID `u64`, schema version `u32`, and field count `u32`, followed by schema-codec field data.
- `OBJECT_DELETE` carries OID `u64`, class ID `u64`, and last schema version `u32`.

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
- All mutation records and the commit record carry the same transaction ID.

### Abort record

```text
payload_major u8
payload_minor u8
reason u8
reserved u8
mutation_count u32
mutation_digest[32]
```

- Reason `1` is explicit rollback; reason `2` is recovery.
- Abort does not apply mutations, does not advance the hash-chain head, and carries no commit timestamp.
- Recovery appends and forces an `ABORT` record when an aborted transaction spans sealed segments, before later commits are accepted.

### Checkpoint format

A checkpoint contains a 104-byte header:

```text
magic[8]
major u8
minor u8
flags u16
header_length u32 = 104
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
transaction_high_water u64
content_length u64
header_crc32c u32
```

The header CRC covers every preceding byte.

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
- Block payloads use the same subformat-version prefix as typed record payloads.
- Blocks are ordered as schemas by class ID and schema version, index definitions by index ID, then objects by ascending OID.

The checkpoint trailer is:

```text
sha256[32]
signature_length u32
signature_bytes[signature_length]
```

- SHA-256 covers every preceding byte in the checkpoint file.
- Signature length is zero outside signed mode.
- Signed-mode signature semantics are owned by **Integrity Format and Keys**.
- Checkpoint transaction ID must equal its transaction high-water mark.
- OID high-water mark must be at least the greatest live OID.
- Every published checkpoint generation is retained.
- Recovery ignores temporary files and unreferenced checkpoint generations without deleting them automatically.

Database creation publishes a genesis checkpoint at transaction ID `0` and an initial manifest before accepting writes.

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
- Active segment, transaction high-water mark, OID high-water mark, and current chain head are derived by scanning the authoritative checkpoint plus mutation log.
- Signature length is zero outside signed mode; signed semantics belong to **Integrity Format and Keys**.

### Publication and rotation

- Manifest and checkpoint publication uses same-directory temporary files, force before atomic move, directory sync afterward, and no copy/delete fallback.
- A new segment's header and file contents are forced and its directory entry synchronized before any commit depends on it.
- Rotation occurs before a record that does not fit the configured segment size.
- A single record larger than the configured segment size may occupy an otherwise empty oversized segment; records are never split.

### Recovery and compatibility

- Recovery requires contiguous segment sequences and valid previous-segment links.
- Gaps, duplicates, unknown core records, and records after an unresolved transaction boundary are fatal.
- A fully present bad-CRC record is fatal, including at the tail.
- Only a short incomplete uncommitted record at the final active EOF is a recoverable crash tail.
- Simple aborted tails are truncated and the new size forced before new appends.
- Spanning aborted transactions receive a durable `ABORT` boundary.
- Ambiguous force or publication outcomes poison writes in memory until close and read-only reconciliation. No special poison record is written, and transaction IDs are not reused before reconciliation.
- A valid commit found during reconciliation is treated as committed even if the caller previously received an error; valid mutations without a commit are aborted.
- A time-travel target before the first commit resolves to the genesis empty Current State at transaction ID `0`.
- Corruption errors identify file, byte offset, record or block type, transaction ID when known, expected value, and actual value.
- Unknown major versions are rejected. Same-major evolution permits only explicitly skippable optional records; breaking changes require a new major version.

Architectural record: [Version 1 Storage Format Contract](../../../docs/adr/0011-version-1-storage-format.md).
