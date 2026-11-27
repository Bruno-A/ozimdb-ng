/**
 * Immutable database durability and API-mediated module-opening configuration.
 *
 * <p><strong>Scope:</strong> these public configuration types are compatibility
 * API within OZimDB 1.x. The MVP exposes only the strict local durability profile;
 * platform-specific or best-effort alternatives are outside that compatibility
 * surface.</p>
 *
 * <p><strong>Null policy:</strong> builder arguments and accessor results are
 * non-null. A null module, package name, duration, profile, policy, adapter,
 * tokenizer, or integrity configuration is rejected.</p>
 *
 * <p><strong>Threading:</strong> configuration values and their builders are
 * immutable and may be shared between threads. They do not own mutable operation
 * state and require no synchronization.</p>
 *
 * <p><strong>Lifecycle:</strong> configuration is validated while building and
 * before open. {@link ModuleOpeningPolicy} records declarations only; it performs
 * no {@code Module.addOpens} call. Actual qualified opening is deferred
 * to the operation that requires deep reflective access.</p>
 *
 * <p><strong>Extension rules:</strong> unnamed modules require no opening and are
 * accepted as a no-op. Named-module declarations use syntactically valid Java
 * package names and target {@code ozimdb.api}; applications do not name internal
 * modules or use JVM opening workarounds. Durability profiles have no public
 * constructor and are selected only through their documented factories.</p>
 */
package org.ozim.db.api.config;
