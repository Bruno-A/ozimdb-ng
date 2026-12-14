/**
 * The narrow durable-storage seam of the storage engine.
 *
 * <p><strong>Scope.</strong> This package declares exactly the platform
 * mechanics the durability contract constrains: a file write, a truncation, an
 * explicit force, an atomic move, a directory synchronization, a commit
 * publication, and a lease release. It exposes no storage layout, no record
 * format, and no engine type.</p>
 *
 * <p><strong>Compatibility.</strong> Not compatibility API. The package is
 * qualified-exported to {@code ozimdb.internal.engine} (the implementer) and to
 * {@code ozimdb.test.support} (the decorating fault driver), as
 * {@code docs/adr/0014-durable-storage-seam-ownership.md} requires.</p>
 *
 * <p><strong>Null policy.</strong> Every parameter is non-null. A null argument
 * fails fast with {@link java.lang.NullPointerException} before any filesystem
 * access.</p>
 *
 * <p><strong>Threading.</strong> Implementations are not required to be
 * thread-safe. The engine serializes writers, so one instance is driven by one
 * thread at a time.</p>
 *
 * <p><strong>Lifecycle.</strong> An instance holds no open handle between
 * calls. Each operation opens and closes what it needs, so a decorated
 * implementation can be installed and removed without closing anything.</p>
 *
 * <p><strong>Extension rules.</strong> The method set is closed and mirrors the
 * operations the crash-test matrix injects at. Adding an operation is a
 * contract change, not an additive convenience. The test-side injection hooks
 * (decorator registry, checkpoint control, query-plan recorder) also live in
 * this package under ADR 0014's placement rule: a hook in the engine would
 * make test-support depend on the engine and close a module cycle, while this
 * package is already read by both real consumers.</p>
 */
package org.ozim.db.internal.storage.seam;
