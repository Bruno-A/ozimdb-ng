# 26: CLI, Windows offline posture, and History/Audit gate

**What to build:** CLI users can verify/export/restore with stable reports and exit codes, while Windows retains only the documented read-only offline exception.

**Blocked by:** 25 — OID-preserving State Restore.

**Governed by:** [Offline History Contract](../../ozimdb-mvp/issues/10-offline-history-contract.md), [Windows Directory Durability Posture](../../ozimdb-mvp/issues/15-windows-directory-durability.md), [Milestone Acceptance Gates](../../ozimdb-mvp/issues/14-milestone-acceptance-gates.md).

**Status:** ready-for-agent

**Milestone:** History/Audit

- [ ] `verify`, `export`, and `restore` route through the shared Java API with exact option validation, stdout/stderr discipline, deterministic reports, and exit codes 0–4.
- [ ] Failed `verify` still emits its report; failed export/restore emit no success document; malformed PEM, duplicate IDs, and non-Ed25519 keys fail closed.
- [ ] Windows read-only open/verify/reconstruct/materialize tests pass without durability claims.
- [ ] Windows export/restore fail with `DURABILITY_UNSUPPORTED` before temporary or destination files are created.
- [ ] Signed-integrity and offline-history examples pass; benchmark Smoke covers recovery and Offline History.
- [ ] Clean acceptance reruns every prior milestone and retains the History/Audit evidence bundle.
