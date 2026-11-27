/**
 * Integrity configuration, external key providers, key values, and immutable
 * verification reports.
 *
 * <h2>Scope</h2>
 * This package declares the public integrity policy and report model. It does not
 * perform cryptographic operations, filesystem access, key-store loading, or
 * database verification. Private key material is never persisted by OZimDB.
 *
 * <h2>Compatibility</h2>
 * This package is source- and binary-compatible within OZimDB 1.x minor releases;
 * changes are additive. {@link org.ozim.db.api.integrity.VerificationIssueCode} is
 * instead closed for Verification Report schema version 1 and changes only with a
 * new report schema version.
 *
 * <h2>Null policy</h2>
 * Builder arguments, provider references, key identities, key material, issue
 * codes/phases, report status/authenticity/counts, and report collections are
 * non-null. Report integrity mode, Database UUID, checkpoint sequence,
 * verified-through transaction, and Chain Head are nullable until established;
 * Chain Head is always null in NONE mode. Issue location, key, and text fields
 * are nullable when inapplicable. Optional return values use {@link
 * java.util.Optional}; optional parameters and collections do not.
 *
 * <h2>Threading</h2>
 * Configuration, key records, issues, and reports are immutable and safe for
 * concurrent publication. Provider implementations are application-owned and must
 * define their own threading behavior. Building configuration never invokes a
 * provider; the owning operation obtains and validates a provider snapshot.
 *
 * <h2>Lifecycle</h2>
 * Integrity mode is fixed at database creation. External providers own key
 * loading, rotation, retention, and destruction; OZimDB retains no private keys.
 * Immutable reports remain usable after the database or offline facade closes.
 *
 * <h2>Extension rules</h2>
 * Applications supply {@link
 * org.ozim.db.api.integrity.SigningKeyProvider} and {@link
 * org.ozim.db.api.integrity.VerificationKeyProvider} explicitly. Providers are
 * never discovered through {@link java.util.ServiceLoader}; no implicit key-store
 * or provider-name convention exists.
 */
package org.ozim.db.api.integrity;
