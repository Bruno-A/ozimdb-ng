# Windows Directory Durability Posture

Type: grilling
Status: resolved
Blocked by:

## Question

Should strict OZimDB durability support Windows through a validated native NTFS directory-sync adapter, offer an explicitly administrative volume-flush option, or exclude Windows from strict-mode support until a portable or native solution is qualified?

## Answer

Accepted by Bruno on 2026-11-25.

### Decision

Strict Windows durability is excluded from the MVP. OZimDB will not ship a native NTFS adapter, administrative volume-flush mode, automatic elevation, or best-effort durability profile in this effort.

The platform evidence is:

- Java 17's default Windows provider cannot portably open and force a directory.
- `FlushFileBuffers` requires `GENERIC_WRITE`; flushing an entire volume requires administrative privileges.
- `NtCreateFile` documents that directory handles must not request `FILE_WRITE_DATA` or `FILE_APPEND_DATA`, while `NtFlushBuffersFileEx` documents `STATUS_ACCESS_DENIED` when the handle has neither write nor append access. The public documentation therefore does not define a supported standard-user directory-flush sequence.
- `MoveFileExW` with `MOVEFILE_WRITE_THROUGH` does not document same-volume rename/replacement namespace durability; its explicit flush guarantee is described for copy-and-delete moves.
- API success still depends on the filesystem, filter stack, controller, firmware, and storage cache honoring flush requests.

Primary references:

- [FlushFileBuffers](https://learn.microsoft.com/en-us/windows/win32/api/fileapi/nf-fileapi-flushfilebuffers).
- [NtCreateFile](https://learn.microsoft.com/en-us/windows/win32/api/winternl/nf-winternl-ntcreatefile).
- [NtFlushBuffersFileEx](https://learn.microsoft.com/en-us/windows-hardware/drivers/ddi/ntifs/nf-ntifs-ntflushbuffersfileex).
- [MoveFileExW](https://learn.microsoft.com/en-us/windows/win32/api/winbase/nf-winbase-movefileexw).
- [Java 17 Durability Semantics](01-java17-durability-semantics.md).

### Runtime behavior

- `Database.open` on Windows fails before creating the directory, acquiring the Directory Lease, probing storage, or writing `LOCK`, `MANIFEST`, checkpoint, or Mutation Log files.
- The failure is `DurabilityException` with `ErrorCode.DURABILITY_UNSUPPORTED`.
- Structured context includes `DurabilityProfile`, path, OS name, and `DurabilityUnsupportedReason.WINDOWS_DIRECTORY_SYNC_UNAVAILABLE`.
- `DurabilityProfile` continues to expose only `strictLocal()`. There is no public Windows, administrative, or best-effort profile constant or constructor.
- OZimDB never requests elevation and never uses volume-wide `FlushFileBuffers` as a workaround.

### Offline exception

Read-only offline audit does not require durable namespace publication. Windows may therefore run:

- `OfflineHistory.open`.
- Full-history verification.
- Raw reconstruction by TransactionId or Commit Timestamp.
- Java materialization.

`export` and `restore` perform durable output publication and fail with `DurabilityException` / core `DURABILITY_UNSUPPORTED` before creating temporary or destination files; they do not use `OfflineHistoryException` for this platform-publication failure. This exception makes no Windows durability claim.

### CI and documentation

Windows CI still compiles the code and runs API, schema, query, crypto, and read-only offline tests that do not require strict durable open. Storage-open tests assert fail-fast behavior and no filesystem side effects.

Public documentation states that strict durable open, export, and State Restore are limited to qualified local profiles and currently exclude Windows. Read-only offline verification, reconstruction, and materialization may run on Windows without a durability claim.

### Scope and re-entry criteria

Strict Windows durable open/export/restore is out of scope until a separate effort establishes all of the following:

1. A documented or Microsoft-supported standard-user directory-flush sequence.
2. NTFS and local-volume qualification, including relevant Windows versions and architectures.
3. Native packaging without `Unsafe`, deprecated JVM internals, or mandatory third-party runtime dependencies.
4. Deterministic crash/fault tests for every namespace-publication boundary.
5. Real power-loss or qualified VM-snapshot evidence on the claimed storage stack.

Until then, Windows strict support fails closed rather than silently weakening the durability contract.
