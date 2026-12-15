/**
 * Offline history targets, immutable options, and reconstruction/materialization
 * result values.
 *
 * <h2>Scope</h2>
 * This package declares the read-only Offline History facade for a quiescent
 * Database Directory, History Targets, runtime hydration inputs, and State
 * Restore results. {@link
 * org.ozim.db.api.history.OfflineHistory#open(java.nio.file.Path,
 * org.ozim.db.api.history.OfflineOptions)} performs complete full-history
 * verification without modifying the source. Reconstruction, materialization,
 * export, and State Restore throw {@link UnsupportedOperationException} until
 * their milestones implement them.
 *
 * <h2>Compatibility</h2>
 * This package is source- and binary-compatible within OZimDB 1.x minor releases;
 * changes are additive. History targets remain a closed hierarchy with exactly
 * the transaction and timestamp variants.
 *
 * <h2>Null policy</h2>
 * Facade arguments, targets, resolved identities, catalogs, reports, result maps,
 * and high-water marks are non-null. Genesis commit metadata is null as specified
 * by {@link org.ozim.db.api.history.ResolvedHistoryTarget}. Offline UUID/key
 * provider, hydration class loader, and restore mode/signer are nullable only when
 * omitted; collections are non-null, null-free, and immutable.
 *
 * <h2>Threading</h2>
 * The Offline History facade is thread-confined. Options, targets, and result
 * values are immutable and safe to publish across threads. A materialized map is
 * structurally immutable, while its domain objects retain ordinary Java mutability
 * and require application synchronization.
 *
 * <h2>Lifecycle</h2>
 * A later implementation acquires the exclusive source lease, verifies complete
 * history before returning, and releases resources through idempotent {@code
 * close}. Source files are never modified by reconstruction or export. Immutable
 * Historical State, Materialized History, Restore Result, and Verification Report
 * values remain usable after close.
 *
 * <h2>Extension rules</h2>
 * Raw reconstruction is class-independent and never loads domain classes,
 * adapters, Upcasters, or custom tokenizers. Java materialization uses only the
 * explicit class loader, Schema Bindings, Upcasters, adapters, and module-opening
 * policy supplied in {@link org.ozim.db.api.history.HydrationOptions}; it performs
 * no binary-name inference or implicit service discovery.
 */
package org.ozim.db.api.history;
