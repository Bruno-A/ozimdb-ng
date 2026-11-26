# Persisted Index Key Comparators

Status: accepted
Date: 2026-11-26
Ticket: [Index Key Type and Comparator Contract](../../.scratch/ozimdb-mvp/issues/31-index-key-type-and-comparator-contract.md)

## Context

Codec canonical bytes provide deterministic storage identity, not query semantics. Java natural ordering is also inconsistent with a durable contract: `UUID.compareTo` is signed, enum ordinals depend on declaration order, `BigDecimal.equals` is scale-sensitive, and several temporal types are not `Comparable`.

## Decision

OZimDB defines a fixed comparator table for a conservative ordered-key SchemaType set. Numeric types use numeric order; strings, characters, and enums use Unicode/UTF-8 order; UUIDs and byte arrays use unsigned byte order; BigDecimal equality is numeric; Float/Double use total order with distinct signed zeros and equal NaNs; temporal types use the explicit component/instant rules in the ticket.

Period, ZonedDateTime, ZoneId, opaque values, references, arrays, collections, and Optional are equality-only. Reference operands must resolve to an attached OID. Adapter-declared persisted String values may use full-text indexing. Composite ordered indexes require 2..32 distinct eligible FieldIds. No custom comparator SPI is added, physical index encodings implement the fixed comparators rather than reuse codec bytes, and private keys compare the complete semantic tuple before any tie-break.

## Consequences

- Query, index probes, sorting, migration rebuilds, and scan fallback share one durable semantic contract across JDK vendors and classloaders.
- Enum declaration reorder has no effect; rename/removal remains an explicit migration.
- Codec identity remains byte-canonical and scale-sensitive, deliberately separate from query equality.
- Ineligible types can still use equality scans but cannot define ordered indexes or range/sort operations.
- Index descriptors and storage/export grammar remain unchanged; comparator behavior derives from retained SchemaType.
- Comparator semantics are immutable for storage major version 1. Changing them requires a new storage major or explicit durable comparator identity/migration.
