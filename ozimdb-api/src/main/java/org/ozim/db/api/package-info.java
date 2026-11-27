/**
 * Core OZimDB database lifecycle, sessions, transactions, and identities.
 *
 * <p><strong>Scope:</strong> this package is the source- and binary-compatible
 * foundation of the public Java 17 API. It is compatibility API within OZimDB
 * 1.x; packages under {@code org.ozim.db.api.internal} and implementation modules
 * are not compatibility API.</p>
 *
 * <p><strong>Null policy:</strong> arguments and return values are non-null unless
 * explicitly documented. Optional results use {@link java.util.Optional}; Optional
 * is not accepted as a parameter or used as a collection element type.</p>
 *
 * <p><strong>Threading:</strong> {@link Database} is thread-safe. A
 * {@link Session}, {@link ReadTransaction}, and {@link WriteTransaction} is
 * thread-confined and must be used by its owning thread.</p>
 *
 * <p><strong>Lifecycle:</strong> database, session, and transaction close methods
 * are idempotent. Closing a database or session refuses active transactions;
 * closing an uncommitted write transaction aborts it. Immutable query results and
 * identifiers remain usable after their originating transaction closes.</p>
 *
 * <p><strong>Extension rules:</strong> consumers configure databases through
 * {@link DatabaseBuilder} and register explicit adapters and tokenizers. Implicit
 * service discovery is not used for extension points, and consumers must not
 * depend on internal implementation packages.</p>
 */
package org.ozim.db.api;
