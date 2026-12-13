/**
 * The version-1 schema and value codec.
 *
 * <p><strong>Scope.</strong> This package owns the full accepted Schema Value
 * Binary Codec contract: the recursive {@code SchemaType} tags (scalar,
 * temporal, reference, container, Optional, and opaque); every
 * {@code IRValue} tag including temporal bodies, canonical containers,
 * Optional, OID references, and opaque adapter values; and the
 * {@code SCHEMA_DEFINE} descriptor, durable catalog binding, and migration
 * path bodies plus the checkpoint catalog entries that sit after the
 * identity prefix storage frames. The scalar subset of ticket 12a is a
 * strict byte-identical subset of this grammar.</p>
 *
 * <p><strong>Compatibility.</strong> Not compatibility API. It is
 * qualified-exported only to {@code ozimdb.internal.engine}. Its byte layouts
 * are fixed by storage major version 1; a layout change requires a new major.</p>
 *
 * <p><strong>Null policy.</strong> Every parameter of the codec entry points is
 * non-null, and a null fails fast with {@link java.lang.NullPointerException}
 * before any byte is read or written. The diagnostic and decoded records
 * document which of their components are nullable.</p>
 *
 * <p><strong>Threading.</strong> The codec entry points are stateless and may be
 * called from any thread. The package-private reader and writer are single-use
 * cursors owned by the calling thread, and a decoded value holds no shared
 * mutable state.</p>
 *
 * <p><strong>Lifecycle.</strong> No resource is opened or leased here. Encoding
 * produces an immutable byte array; decoding reads a caller-supplied array and
 * publishes nothing until the whole value has been validated.</p>
 *
 * <p><strong>Extension rules.</strong> The tag tables are closed for storage
 * major version 1. A tag outside the tables is fatal
 * ({@link org.ozim.db.internal.schema.codec.SchemaValueCodecFailure#UNKNOWN_TAG});
 * new tags require a new storage major, never an in-place redefinition.</p>
 */
package org.ozim.db.internal.schema.codec;
