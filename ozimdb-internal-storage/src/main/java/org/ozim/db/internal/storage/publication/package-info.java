/**
 * The version-1 checkpoint and Manifest envelopes.
 *
 * <p><strong>Scope.</strong> This package owns the durable publication artifacts
 * of one database directory: the 112-byte checkpoint header, the framed content
 * blocks, the checkpoint trailer SHA-256 and signature envelope, the 152-byte
 * {@code MANIFEST} layout and its exact checkpoint binding, the recognized
 * artifact names, and the force/move/sync publication sequence. It performs no
 * database creation, no directory lease, no mutation-log work, and no recovery.</p>
 *
 * <p><strong>Compatibility.</strong> Not compatibility API. It is
 * qualified-exported only to {@code ozimdb.internal.engine}. Its byte layouts
 * are fixed by storage major version 1; a layout change requires a new major.</p>
 *
 * <p><strong>Null policy.</strong> Every parameter is non-null. A null fails fast
 * with {@link java.lang.NullPointerException} or
 * {@link java.lang.IllegalArgumentException} before any durable operation.</p>
 *
 * <p><strong>Threading.</strong> Every decoded value is immutable. Publication
 * is not thread-safe: the engine serializes publication, and the Directory
 * Lease excludes a second owner.</p>
 *
 * <p><strong>Lifecycle.</strong> No resources are held between calls. A failed
 * publication retains its same-directory temporary file, because recovery
 * ignores and retains temporaries rather than deleting them.</p>
 *
 * <p><strong>Extension rules.</strong> The block types, envelope layouts, and
 * artifact names are closed for storage major version 1. The signature envelope
 * is carried opaquely and is interpreted only by
 * {@code ozimdb.internal.crypto.integrity}.</p>
 */
package org.ozim.db.internal.storage.publication;
