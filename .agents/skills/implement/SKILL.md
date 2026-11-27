---
name: implement
description: "Implement a piece of work based on a spec or set of tickets."
disable-model-invocation: true
---

Implement the work described by the user in the spec or tickets.

If the user passes a ticket reference, fetch it from the issue tracker and state its title before starting. If the reference is ambiguous, ask.

Call the Skill tool with "tdd" where possible, at pre-agreed seams.

Run the repository's own typechecking and test commands regularly, then run the full suite once at the end. Direct `javac`, ad-hoc scripts, and copied compiler commands are diagnostic only; completion requires the repository command. Report the exact commands run and any unverified scope.

Once done, call the Skill tool with "code-review" to review the work.

Commit your work to the current branch.
