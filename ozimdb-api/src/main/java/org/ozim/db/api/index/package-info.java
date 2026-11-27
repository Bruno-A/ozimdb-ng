/**
 * Public index definitions, immutable catalog snapshots, and tokenizer extension points.
 *
 * <h2>Scope</h2>
 * This package defines runtime index shapes, transactional registry operations, durable
 * class-independent descriptors, and the explicit tokenizer SPI. Foundation definitions perform
 * pure construction validation only; schema binding, type eligibility, physical index creation,
 * rebuild, and recovery belong to later milestones. Unique indexes and custom comparators are not
 * represented.
 *
 * <h2>Compatibility</h2>
 * This exported package is source- and binary-compatible within OZimDB 1.x minor releases.
 * Changes are additive; incompatible changes require a new major version. Public interfaces grow
 * only through default methods or subordinate interfaces. {@link IndexKind} is additive, so callers
 * must not assume exhaustive switches remain exhaustive.
 *
 * <h2>Null policy</h2>
 * Null arguments are rejected. Builder shape/arity failures raise {@link IllegalArgumentException}.
 * Descriptor field lists are immutable and null-free; {@code tokenizerId} is non-null exactly for
 * {@link IndexKind#FULL_TEXT} and null for every other kind. Tokenizers reject null text and return
 * immutable null-free token lists. Omitting a definition tokenizer records deferred selection of
 * the built-in Unicode tokenizer, not a durable null tokenizer ID.
 *
 * <h2>Threading</h2>
 * Definitions, builders, descriptors, and catalog snapshots are immutable and safe to share.
 * Tokenizer implementations must be deterministic and should be safe for concurrent invocation
 * when registered with a thread-safe database. Registries belong to thread-confined write
 * transactions.
 *
 * <h2>Lifecycle</h2>
 * A write transaction binds accessors to its captured Class IDs and Field IDs. Define and drop are
 * transactional and produce their final net diff at commit. {@link IndexId} is structural identity
 * and committed IDs are never reused. Catalogs are immutable snapshot values; old snapshots retain
 * their pinned descriptors after later commits or rebuilds. Foundation catalog construction is
 * package-private until engine factories are introduced.
 *
 * <h2>Extension rules</h2>
 * {@link Tokenizer} is the only index extension point and is registered explicitly; implicit
 * {@link java.util.ServiceLoader} discovery is not used. Duplicate tokenizer IDs are rejected by
 * database configuration. There is no comparator SPI, and tokenizer identity must remain stable
 * for durable full-text definitions.
 */
package org.ozim.db.api.index;
