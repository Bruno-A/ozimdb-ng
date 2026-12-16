# Issue tracker: Local Markdown

Issues and specs for this repo live as markdown files in `.scratch/`.

## Layout

Two trees share this tracker, and ticket numbers are per-tree:

- `.scratch/ozimdb-mvp/` is the decision tree: `map.md`, the consolidated `spec.md`, and the resolved decision tickets.
- `.scratch/ozimdb-implementation/` is the executable tree: one ticket per file under `issues/`, and no `spec.md`. Read the consolidated spec from the decision tree.

`/implement` takes a path from the implementation tree. A bare issue number is ambiguous until its tree is named.

## Conventions

- One feature per directory: `.scratch/<feature-slug>/`
- The spec is `.scratch/<feature-slug>/spec.md`
- Implementation issues are one file per ticket at `.scratch/<feature-slug>/issues/<NN>-<slug>.md`, numbered from `01`, never a single combined tickets file
- Triage state is recorded as a `Status:` line near the top of each issue file (see `triage-labels.md` for the role strings)
- Comments and conversation history append to the bottom of the file under a `## Comments` heading
- An implementation ticket names the decisions that govern it in a `**Governed by:**` line under `**Blocked by:**`, linking the decision tickets by title. A ticket that inherits an error code, a lifecycle state, or a storage rule inherits the decision that owns it, so the implementer reads the accepted contract rather than only the implementation summary. `TicketEvidenceAcceptanceTest` (in `org.ozimdb.buildsupport`) requires the pointer and checks that every decision it names exists.
- A ticket whose checklist closes named coverage rows (for example rows of the crash-matrix coverage index) names, in its checklist, every suite the index lists as evidence for those rows — not only the primary suite — so no named suite silently keeps partial evidence after the row is recorded as complete.

## Closing an implementation ticket

Apply every step, in order; the ticket is closed when every step is done and the working tree is clean.

1. **Run the owning suites first, then the gate.** Suites for the packages the change touches run targeted (`./gradlew acceptanceTest --tests …`) before the full gate. A change that grows a production source also runs `JavaSourceLayoutAcceptanceTest` targeted: the 700-line ceiling is cheap to check and expensive to learn at the gate. A change to a seam or fault-vocabulary type also searches the acceptance tests for pinned contract lists naming that type — exact enum/set assertions such as `TestSupportIsolationAcceptanceTest`'s `FAULT_EVENTS` — and updates them in the same change; the full gate is the late way to learn a list exists.
2. **Update every index the checklist names.** A ticket that closes coverage rows flips each row's Modes to `all three`, clears its Gap cell, and recounts the index summary table and its narrative count.
3. **Tick, comment, evidence.** Tick each checklist box only with its proof in hand. Append dated `## Comments` recording what landed and every contract amendment. Append the evidence table: every ticked requirement names its proving suite(s), including every suite the coverage index lists for its rows. Name the gate command (`./gradlew clean acceptance`) in the comment at this step, before step 5 records its count: `TicketEvidenceAcceptanceTest` requires a named Gradle command in the ticket, so a command recorded only after the first gate run makes that run fail on evidence alone and forces a second clean run. Run `TicketEvidenceAcceptanceTest` targeted (`org.ozimdb.buildsupport.TicketEvidenceAcceptanceTest`) immediately after appending the evidence table; this step is done only when that targeted run is green — learning the table shape at the full gate costs a second clean run (retro 2026-12-15).
4. **Amend contracts in the same change.** Behaviour or contract changes update the governing ADR, signature addendum, or public API contract now (see `CODING_STANDARDS.md`, Contract first), and the ticket's paragraph in `docs/delivery/implementation-handoff.md` gains the new sentences. A ticket that flips a status greps for the phrases it supersedes (`not accepted`, `stay unticked`, `have not been run`, the old revision hash) across the handoff status line, README, and final-evidence docs and updates every hit in the same change (retro 2026-12-16, ticket 30).
5. **Run the gate.** `./gradlew clean acceptance` passes, with the test count recorded in the ticket comment. `./gradlew qualifiedAcceptance` is bound to the revision its trials were recorded at (ticket 11: `5695b68`): at any later revision it fails on that pin alone, by design. Record that deviation in the ticket comment instead of re-claiming qualification; rerunning the rig is a separate operator run (see ticket 29).
6. **Commit, do not push.** Commit on `main` with a semantic prefix (`feat:`, `fix:`, `docs:`, `test:`). A sub-ticket does not tick its parent or umbrella ticket; the parent closes when the maintainer accepts the gate.

## When a skill says "publish to the issue tracker"

Create a new file under `.scratch/<feature-slug>/` (creating the directory if needed).

## When a skill says "fetch the relevant ticket"

Read the file at the referenced path. The user will normally pass the path or the issue number directly.

## Wayfinding operations

Used by `/wayfinder`. The **map** is a file with one **child** file per ticket.

- **Map**: `.scratch/<effort>/map.md` (the Notes / Decisions-so-far / Fog body).
- **Child ticket**: `.scratch/<effort>/issues/NN-<slug>.md`, numbered from `01`, with the question in the body. A `Type:` line records the ticket type (`research`/`prototype`/`grilling`/`task`); a `Status:` line records `claimed`/`resolved`.
- **Blocking**: a `Blocked by: NN, NN` line near the top. A ticket is unblocked when every file it lists is `resolved`.
- **Frontier**: scan `.scratch/<effort>/issues/` for files that are open, unblocked, and unclaimed; first by number wins.
- **Claim**: set `Status: claimed` and save before any work.
- **Resolve**: append the answer under an `## Answer` heading, set `Status: resolved`, then append a context pointer (gist + link) to the map's Decisions-so-far in `map.md`.
