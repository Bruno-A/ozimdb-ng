/**
 * The version-1 scalar schema and value codec.
 *
 * <p><strong>Scope.</strong> This package owns the scalar subset of the accepted
 * Schema Value Binary Codec contract: the {@code SchemaType} tags for primitives,
 * boxed primitives, and the scalar simple types; the {@code IRValue} tags for
 * null, boolean, integral, floating, decimal, string, enum, UUID, and byte-array
 * values; and the {@code SCHEMA_DEFINE}, {@code OBJECT_PUT}, and
 * {@code OBJECT_DELETE} bodies that sit after the identity prefix storage
 * frames. The eleven temporal kinds, the container and Optional kinds, OID
 * references, opaque adapter values, durable catalog bindings, and migration
 * paths stay with ticket 12 and are rejected here as outside this grammar.</p>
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
 * major version 1. A tag outside the tables is fatal; a version-1 tag this
 * scalar grammar does not yet implement is rejected as
 * {@link org.ozim.db.internal.schema.codec.SchemaValueCodecFailure#OUTSIDE_SCALAR_GRAMMAR}
 * so ticket 12 can extend the grammar without changing a scalar byte.</p>
 */
package org.ozim.db.internal.schema.codec;
