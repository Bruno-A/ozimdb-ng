/**
 * Stable core and offline exception hierarchies with machine-readable codes.
 *
 * <p><strong>Scope:</strong> this package is compatibility API within OZimDB 1.x.
 * Core {@link org.ozim.db.api.exception.ErrorCode} values are additive;
 * {@link org.ozim.db.api.exception.OfflineErrorCode} is closed for its versioned
 * offline taxonomy. Human-readable exception messages are not machine-contract
 * data.</p>
 *
 * <p><strong>Null policy:</strong> error codes and operations are required and
 * non-null, and operations cannot be blank. A structured context may be null when
 * no context applies; individual context fields are null only when inapplicable
 * to the documented failure. Causes are nullable.</p>
 *
 * <p><strong>Threading:</strong> exceptions and their nested context records are
 * immutable and may be inspected from any thread after propagation. Collection
 * context is defensively copied; exceptions provide no synchronization of their
 * own.</p>
 *
 * <p><strong>Lifecycle:</strong> category exceptions identify deterministic
 * operation failures and preserve the original cause when one exists. Lifecycle,
 * transaction, query, schema, integrity, and durability failures retain their
 * applicable structured diagnostics for logging and recovery decisions.</p>
 *
 * <p><strong>Extension rules:</strong> consumers dispatch on category and code,
 * not message text, and must tolerate new core enum constants. Custom
 * offline-history failures do not join the core hierarchy. Public nested context
 * records expose structured data without exposing implementation internals.</p>
 */
package org.ozim.db.api.exception;
