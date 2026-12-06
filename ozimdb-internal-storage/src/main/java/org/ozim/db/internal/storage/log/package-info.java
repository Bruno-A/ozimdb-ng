/**
 * The version-1 segmented mutation log.
 *
 * <p><strong>Scope.</strong> This package owns the deterministic framing of the
 * accepted Storage Format Contract: the 56-byte segment header, the 32-bit
 * framed mutation record, the four-byte payload version prefix, CRC32C coverage,
 * the transaction reservation and terminal sequence, exact-fit and oversized
 * segment rotation, the three integrity-extension carriage rules, and the
 * transaction, OID, and index high-water allocators. It performs no database
 * creation, no checkpoint or manifest publication, no crash-tail repair, and no
 * session management.</p>
 *
 * <p><strong>Compatibility.</strong> Not compatibility API. It is
 * qualified-exported only to {@code ozimdb.internal.engine}. Its byte layouts
 * are fixed by storage major version 1; a layout change requires a new major.</p>
 *
 * <p><strong>Null policy.</strong> Every parameter is non-null. A null fails
 * fast with {@link java.lang.NullPointerException} or
 * {@link java.lang.IllegalArgumentException} before any durable operation.</p>
 *
 * <p><strong>Threading.</strong> A {@link org.ozim.db.internal.storage.log.MutationLog}
 * and its transactions are not thread-safe. The engine serializes writers, so
 * one log instance is driven by one thread at a time. Opening the same
 * directory twice concurrently is excluded by the Directory Lease.</p>
 *
 * <p><strong>Lifecycle.</strong> A log must be closed after use. {@code close()}
 * performs no durable write: it only releases the in-memory handle, so a caller
 * that must abort an open reservation does so explicitly.</p>
 *
 * <p><strong>Extension rules.</strong> The record types, payload layouts, and
 * segment naming are closed for storage major version 1. Unknown core record
 * types are fatal; only a record carrying the skippable-optional flag under the
 * same major may be skipped.</p>
 */
package org.ozim.db.internal.storage.log;
