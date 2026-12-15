# Qualified Linux Profile and Real-Platform Trial Subset

Status: implementation contract for ticket 11 (Qualified Linux Durable Core gate and
Smoke evidence), under [Milestone Acceptance Gates](../../.scratch/ozimdb-mvp/issues/14-milestone-acceptance-gates.md),
[Java 17 Durability Semantics](../../.scratch/ozimdb-mvp/issues/01-java17-durability-semantics.md), and
[Windows Directory Durability Posture](../../.scratch/ozimdb-mvp/issues/15-windows-directory-durability.md).
The machine-readable form of this profile is [qualified-profile.json](qualified-profile.json); the two documents
name the same subset, and `QualifiedEvidenceAcceptanceTest` proves they agree.

## Claimed profile

The strict-local claim is made for one explicitly named profile. Trial evidence is produced
on a VirtualBox guest, so the claimed filesystem/device stack is the guest's; the host is the
harness and is recorded as such, never as the claimed device.

| Field | Pinned value |
|---|---|
| Hypervisor | VirtualBox 7.0.16 (`--hostiocache=off` on the AHCI controller) |
| Guest OS | Ubuntu 24.04.3 LTS, kernel 6.8.0-155-generic (recorded exactly in every trial record) |
| Runtime | OpenJDK 17.0.21.1 (Ubuntu build 17.0.21.1+2-1-24.04.1), pinned in `qualified-profile.json` and recorded in every trial record |
| Filesystem | ext4 on the guest virtual disk, mount options recorded in every trial record |
| Durability Profile | `strictLocal` |

A trial record whose profile fields differ from the pin in `qualified-profile.json` is not
evidence for this profile. The pin was established when the guest baseline was frozen
(2026-12-12) and records the exact patch seen in the guest.

Podman containers are not a trial rig and carry no claim: a container shares the host kernel
and page cache, so stopping or snapshotting it is a killed-process test, which the acceptance
gates explicitly refuse as power-loss evidence. Unforced writes survive a container stop
because the host page cache survives it.

## Trial discipline

Each trial is one independent cycle: restore the frozen guest baseline, cold-boot, run the
workload to the named durable boundary in the named Integrity Mode, signal and stop, take the
disk snapshot **at** that boundary, power the guest off without resuming the workload,
restore the crash snapshot, discard saved RAM state (`discardstate`, cold boot), and reopen
the database in the guest. The recovered state must lie in the permitted-image set the crash
matrix defines for that boundary. A snapshot taken *before* the workload and restored after
it is time travel, not a crash image, and proves nothing. Before any trial counts, the rig
passes a canary: a forced file must survive the cycle and cache-only state must not.

Every applicable cell — one row in one Integrity Mode — needs at least three independent
trials. Deterministic fault injection stays the primary evidence layer; these trials are the
separate real-platform layer and neither substitutes for the other.

## Rig operation

Hard-won operating facts for `tools/qualified-vm/run_trials.py`; keep this list current
when a rig session teaches a new one.

- Guest creation: VirtualBox's unattended preseed templates predate Ubuntu's subiquity
  installer and do not drive a 24.04 server install. Use the NoCloud route instead: a
  `CIDATA` ISO carrying `user-data`/`meta-data` as the second CD, boot the install ISO,
  interrupt GRUB (`e` repeatedly from ~4s after reset), switch to the command line (`c`),
  then `set root=(cd)`, `linux /casper/vmlinuz autoinstall ds=nocloud-net;s=/dev/sr1 ---`,
  `initrd /casper/initrd`, `boot`.
- Never put a shared-folder fstab entry in the guest before the share exists on the host:
  the boot then lands in emergency mode. The share is only needed during `setup`.
- Baseline snapshot names must be unique per setup. Deleting the current snapshot by
  name does not reliably remove it, and restore-by-name picks the oldest duplicate —
  which silently restores stale guest state. `setup` writes the live name and revision
  to `qualified-evidence/share/baseline.json`.
- File transfer: `copyto` with an explicit destination file per source (the
  `--target-directory` form misbehaves on VirtualBox 7.0.16), and `cp` from a vboxsf
  share can produce empty files. Verify md5s in the guest after transfer, `sync` before
  snapshotting (a live snapshot captures the virtual disk, not guest page cache), and
  `setup` re-verifies after a post-restore smoke boot.
- Cold boot after restore requires `discardstate`: a snapshot of a running VM may carry
  saved RAM state back in, page cache included.
- `setup` refuses a dirty tree; `all` refuses a dirty tree at launch and a baseline
  whose revision is not HEAD. Trial records bind to the baseline revision, so any code
  commit after baselining starts a new evidence epoch.

## Volume

| Rows applicable | 41 |
|---|---:|
| Integrity Modes per row | 3 |
| Cells | 123 |
| Minimum independent trials (3 per cell) | 369 |

## Unsupported platforms

These carry no strict durability claim and are listed in every qualified evidence bundle:
Windows strict durable open/export/restore, tmpfs, network filesystems, FUSE, removable
storage, unqualified virtual storage, and Podman-container rigs. Windows remains fail-fast
with `DURABILITY_UNSUPPORTED` before any filesystem side effect, as
`WindowsPreflightAcceptanceTest` proves; that exclusion is scope, not Windows evidence.
[Platform Evidence](platform-evidence.md) states the claimed profile, this exclusion list,
the Windows CI posture, and the operator runs a re-qualification at a new revision requires.

## Applicable subset

A row is applicable when power loss at its boundary leaves a durable image the contract
defines permitted outcomes for, and a snapshot trial can therefore check the recovery
verdict against that set. Rows whose boundary is held only in JVM memory, whose outcome is
same-handle retry or exception semantics, or whose fixture is constructed by tampering with
bytes are not applicable: their durable images, where any exist, are already trialed at the
row that owns the underlying durable operation, and the Basis column says so.

One image class needs stating explicitly: a VM snapshot discards the guest page cache with
RAM, so an unforced frame that was still only in cache can leave a zero or torn region
where a host process-kill showed the complete frame. Where the matrix assigns that image
the fatal outcome (full-length bad CRC or trailing zero region, TL-04/CO-17), the trial
verdict accepts `CORRUPTION_DETECTED` alongside the recoverable outcome instead of
demanding the host-kill image (TX-00, TX-02, TX-03, TX-04, TL-03, TL-05, RC-02).

| Row | Real-platform | Basis |
|---|---|---|
| CR-01 | applicable | Power loss during the probe leaves no authoritative artifacts or only recognized probe/`LOCK` residue. |
| CR-02 | applicable | Power loss after lease acquisition leaves `LOCK` with no live owner; the next boot may acquire. |
| CR-03 | applicable | A torn `LOCK` metadata write is a power-loss image; no writes are accepted from it. |
| CR-04 | applicable | A partial genesis checkpoint temporary may survive; no Manifest may reference it. |
| CR-05 | applicable | Power loss at the genesis rename/sync leaves at most an ignored orphan generation. |
| CR-06 | applicable | A partial initial Manifest temporary is not a valid database. |
| CR-07 | applicable | Power loss at Manifest replacement leaves either nothing or the complete forced genesis pair. |
| CR-08 | applicable | Power loss after complete durable genesis recovers the valid empty genesis unchanged. |
| CR-09 | not applicable | Path-shape precondition, not a crash boundary; no durable image is produced. |
| TX-00 | applicable | A partial BEGIN may be truncated; a forced BEGIN is retained and later terminated. |
| TX-01 | not applicable | Memory failure before any durable append; the durable image is TX-00's. |
| TX-02 | applicable | Torn mutation frames are tail images; no Commit Record means no visible mutations. |
| TX-03 | applicable | Power loss before the pre-commit forces complete leaves an uncommitted tail, never a commit. |
| TX-04 | applicable | A short Commit Record is an uncommitted tail; a complete valid one is reconciled as committed. |
| TX-05 | applicable | Power loss at the final force leaves the commit durable-but-unreported or absent, never partial. |
| TX-06 | not applicable | Current State publication is in-memory; its durable image is TX-05's. |
| TX-07 | not applicable | Caller-return semantics die with the guest; the durable image is RC-01's. |
| TX-08 | applicable | Power loss during the rollback ABORT append leaves one forced reason-1 ABORT or a repairable tail. |
| TX-09 | applicable | The forced reason-1 ABORT with count 0 and SHA-256(empty) is a durable boundary of its own. |
| TX-10 | not applicable | Reordering/replacement fixtures are tamper-constructed; power loss cannot reorder written frames. |
| RT-01 | not applicable | The exact-fit decision emits no durable operation; rotation itself is RT-02 to RT-05. |
| RT-02 | applicable | A partial new-segment header may survive; nothing may depend on it. |
| RT-03 | applicable | Power loss before the new-segment force leaves no dependent record. |
| RT-04 | applicable | Power loss at the directory sync leaves the old or the new segment, never an invalid dependency. |
| RT-05 | applicable | Power loss after durable segment creation leaves a recoverable empty active segment. |
| RT-06 | applicable | A torn oversized record in its own segment is a tail image; the record is never split. |
| RT-07 | applicable | Power loss in a spanning commit leaves every participating segment forced before the Commit Record, or no commit. |
| RT-08 | not applicable | Same-handle retry adoption logic; its durable image is RT-05's. |
| TL-01 | applicable | Power loss at a clean terminal boundary recovers at that exact boundary (the control cell). |
| TL-02 | applicable | Complete mutations without a terminal are recovery-aborted, never applied. |
| TL-03 | applicable | A short torn final frame is a recoverable crash tail at whatever offset power loss left. |
| TL-04 | not applicable | Full-length bad-CRC frames are byte-corruption fixtures, not targetable power-loss images. |
| TL-05 | applicable | A partial active fragment after sealed complete records is truncated; sealed records survive. |
| TL-06 | applicable | Power loss during the recovery ABORT append leaves a terminal ABORT or a reconstructible partial one. |
| TL-07 | applicable | Power loss during tail truncation converges to the same reserved ID and committed prefix. |
| TL-08 | applicable | A second power loss after truncation still consumes the ID; recovery appends exactly one ABORT. |
| CP-01 | not applicable | Capture freezes memory only; the first durable image is CP-02's temporary write. |
| CP-02 | applicable | A partial temporary checkpoint is ignored; the old Manifest stays authoritative. |
| CP-03 | applicable | Power loss before the temporary force completes leaves no rename and no Manifest dependency. |
| CP-04 | applicable | Power loss at the atomic move retains at most a complete valid generation, unreferenced or not. |
| CP-05 | applicable | Power loss at the checkpoint-directory sync precedes any Manifest dependency on the generation. |
| CP-06 | applicable | A partial temporary Manifest is never accepted; the old Manifest stays authoritative. |
| CP-07 | applicable | Power loss at replacement leaves the old or the new complete Manifest, both reconstructing one Current State. |
| CP-08 | applicable | Power loss at the database-directory sync leaves one of the two complete, equivalent Manifests. |
| CP-09 | not applicable | Pinned-reader visibility is in-memory semantics; the durable image is CP-07/CP-08's. |
| CP-10 | not applicable | Same-handle publication retry; its artifacts are CP-02 to CP-08's images. |
| CP-11 | not applicable | Single-flight coalescing is concurrency logic with no durable boundary. |
| CP-12 | not applicable | Frozen timestamp/signer are capture-time values carried by CP-02 to CP-07's artifacts. |
| LS-01 | not applicable | Close refusal while transactions are active is live-handle logic, not a durable image. |
| LS-02 | not applicable | Lease release is volatile OS state; `LOCK` retention is checked in every trial (LS-07). |
| LS-03 | applicable | Power loss while holding the lease is process death at machine scale: `LOCK` remains, the next boot acquires. |
| LS-04 | not applicable | The stale-`LOCK` image is LS-03's; corrupt metadata is the CO-15 fixture. |
| LS-05 | not applicable | Live competing-owner contention has no power-loss image. |
| LS-06 | not applicable | Unlock/close exception handling is live-handle cleanup semantics. |
| LS-07 | not applicable | An invariant, not a boundary: every trial record asserts `LOCK` retention after its crash. |
| LS-08 | not applicable | Close-time ABORT failure semantics; the append image itself is TX-08's. |
| LS-09 | not applicable | Failed-open cleanup is live-handle exception semantics. |
| LS-10 | not applicable | Close joining an in-flight publication is live-handle semantics; the publication images are CP-02 to CP-08's. |
| RC-01 | applicable | A Commit Record that reached the disk before power loss is promoted on reopen, despite the lost caller outcome. |
| RC-02 | applicable | Power loss with no valid Commit Record leaves BEGIN and complete mutations for recovery abort. |
| RC-03 | not applicable | Poisoned-handle behavior is live-handle semantics that die with the guest. |
| RC-04 | not applicable | The repair-transition images are RC-05's and TL-06/TL-07's. |
| RC-05 | applicable | Power loss during tail repair repeats the repair on the next boot; no later commit sneaks in. |
| RC-06 | not applicable | An invariant over recovered state, asserted from every trial record's high-water marks. |
| RC-07 | not applicable | An invariant over log contents after ambiguity, asserted in the RC-01/RC-02 trials. |
| RC-08 | applicable | Power loss at the BEGIN force leaves at most one retained BEGIN, recovery-aborted; the ID is never reused. |
| RC-09 | applicable | Power loss during the durability-confirmation pass leaves an open that the next boot repeats idempotently. |
| CO-01 | not applicable | The same short-tail durable image as TL-03, trialed there. |
| CO-02 | not applicable | Interior-corruption fixture; power loss cannot place later records after a torn frame. |
| CO-03 | not applicable | Invalid-length fixture constructed by tampering. |
| CO-04 | not applicable | Bad-CRC fixture constructed by tampering (see TL-04). |
| CO-05 | not applicable | The same complete-mutations-without-terminal image as TL-02, trialed there. |
| CO-06 | not applicable | Count/digest mismatch fixture constructed by tampering. |
| CO-07 | not applicable | Digest/chain mismatch fixture constructed by tampering. |
| CO-08 | not applicable | Signature/trust fixture constructed by tampering. |
| CO-09 | not applicable | Mode/format mismatch fixture constructed by tampering. |
| CO-10 | not applicable | Segment gap/duplicate/link fixtures constructed by tampering. |
| CO-11 | not applicable | Identity mismatch fixture constructed by tampering. |
| CO-12 | not applicable | Invalid referenced-artifact fixture constructed by tampering. |
| CO-13 | not applicable | Unreferenced-generation artifacts arise in the CP-02/CP-04 trials and are asserted there. |
| CO-14 | not applicable | Unknown-record/version fixture constructed by tampering. |
| CO-15 | not applicable | Corrupt `LOCK` metadata fixture constructed by tampering. |
| CO-16 | not applicable | Environmental read failure is a fault-injection mode, not a power-loss image. |
| CO-17 | not applicable | Trailing zero regions are preallocation fixtures; power loss does not extend files with zeros. |
| CO-18 | not applicable | Unrepaired-interior fixture constructed by tampering. |
| CO-19 | not applicable | Tag/decoding fixtures constructed by tampering. |
| CO-20 | not applicable | Canonical-ordering fixtures constructed by tampering. |
