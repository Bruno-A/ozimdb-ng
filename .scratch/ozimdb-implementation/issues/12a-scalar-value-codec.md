# 12a: Scalar schema and value codec

**What to build:** A scalar schema descriptor and a scalar object round-trip through the version-1 mutation log, so Durable Core can persist, reconstruct, and checkpoint scalar state before the full Graph/Schema value catalogue lands.

**Blocked by:** 04 — Version-1 mutation log transactions, segments, and integrity extensions.

**Status:** ready-for-agent

**Milestone:** Durable Core

- [ ] Every scalar `SchemaType` tag encodes and decodes exactly: the primitive and boxed families, character, string, BigDecimal, BigInteger, UUID, byte array, and enum.
- [ ] Every scalar `IRValue` tag encodes and decodes exactly, including the integral and floating widths, the canonical decimal text form, canonical NaN and distinct signed zero, and strict UTF-8 text.
- [ ] `SCHEMA_DEFINE`, `OBJECT_PUT`, and `OBJECT_DELETE` payloads write the exact `PV1` prefix, then the identity prefix storage already frames, then the descriptor or field body in canonical Field ID order.
- [ ] Decoding is all-or-nothing and rejects unknown tags, a non-`1.0` payload version, non-zero reserved bytes, trailing bytes, invalid strict UTF-8, noncanonical NaN or decimal text, an out-of-range width, and any count or length that does not fit its enclosing payload.
- [ ] Golden scalar vectors are pinned as literal bytes for every tag above, and a scalar object round-trips through the mutation log and the read-only scan unchanged.
- [ ] The remainder of the value grammar stays with ticket 12: the eleven temporal kinds, the container and Optional kinds, OID references as graph edges, opaque adapter values, durable catalog bindings, and migration paths.

## Comments

- 2026-12-07: Split out of ticket 12 during the Durable Core re-plan. Ticket 06 cannot persist or reconstruct a scalar object without the `SCHEMA_DEFINE` and `OBJECT_PUT` bodies that ticket 04 deliberately left opaque, and ticket 12 was declared to start only after the Durable Core gate. This ticket exists for ticket 06, not for the gate directly: the gate's checkpoint clauses are satisfied by tickets 05 and 08, and its "available graph-write families" clause is what makes the tracer load-bearing. Keeping the scalar grammar explicit keeps the full `IRValue` golden-vector catalogue in Graph/Schema where the gate asks for it.
