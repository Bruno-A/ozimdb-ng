/**
 * Version-1 cryptographic integrity primitives.
 *
 * <p><strong>Scope.</strong> This package owns the exact canonical byte
 * encodings of the accepted Integrity Format and Keys contract: the
 * domain-separated hash-chain preimage, the public-key fingerprint, the pure
 * Ed25519 commit signature, and the commit integrity extension. It performs no
 * storage access and no report construction.</p>
 *
 * <p><strong>Compatibility.</strong> Not compatibility API. It is
 * qualified-exported only to {@code ozimdb.internal.engine}. Its byte layouts
 * are fixed by storage major version 1 and change only with that version.</p>
 *
 * <p><strong>Null policy.</strong> Every parameter is non-null; a null fails
 * fast with {@link java.lang.NullPointerException} or
 * {@link java.lang.IllegalArgumentException} before any cryptographic work.</p>
 *
 * <p><strong>Threading.</strong> Every type is immutable and stateless. Digest
 * and signature objects are created per call, so instances are safe for
 * concurrent use.</p>
 *
 * <p><strong>Lifecycle.</strong> No resources are held. There is nothing to
 * close.</p>
 *
 * <p><strong>Extension rules.</strong> The method set is closed. New algorithms
 * or layouts require a new storage major version, never an additive method.</p>
 */
package org.ozim.db.internal.crypto.integrity;
