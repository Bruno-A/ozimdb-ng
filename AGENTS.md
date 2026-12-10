## Agent skills

### Issue tracker

Issues are tracked as local markdown files under `.scratch/`. See `docs/agents/issue-tracker.md`.

### Triage labels

The five canonical triage roles use their default label names. See `docs/agents/triage-labels.md`.

### Domain docs

Domain documentation uses a single-context layout. See `docs/agents/domain.md`.

## Coding standards

Review-enforced judgement calls live in `CODING_STANDARDS.md`; mechanical rules have checks.

## Contracts

The accepted behaviour lives in the decision tree under `.scratch/ozimdb-mvp/`: `spec.md` is the consolidated contract and `issues/` holds the per-decision tickets. The exact public surface — packages, signatures, error codes, and the mapping from an internal failure to a public `ErrorCode` — is in [docs/api/public-api-contract.md](docs/api/public-api-contract.md). Read the decision tickets that govern the behaviour you are changing, not only the implementation ticket.

## Acceptance fixtures

Acceptance fixtures, the named-module harness, and test-side seam hooks: `docs/testing/jpms-fixture-harness.md` — read before adding a fixture or a hook.

## Git workflow

This is an early-phase greenfield project. Work and commit directly on `main` unless the user requests a different branch.
