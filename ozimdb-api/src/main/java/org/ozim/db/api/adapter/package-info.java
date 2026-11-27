/**
 * Explicit custom value-adapter extension points and adapter identities.
 *
 * <h2>Scope</h2>
 * This package is public compatibility API for deterministic Java-to-IR value
 * conversion. Adapters are registered explicitly; they are never discovered as
 * services. The Foundation interface performs no registration or execution.
 *
 * <h2>Compatibility</h2>
 * Public types are source- and binary-compatible within OZimDB 1.x minor
 * releases. Changes are additive; incompatible changes require a new major
 * version. Interface capabilities grow through default methods or subordinate
 * interfaces.
 *
 * <h2>Null policy</h2>
 * Null arguments are rejected unless explicitly documented. The engine handles
 * null before invoking an adapter; adapters exchange non-null logical values and
 * use {@link org.ozim.db.api.schema.IRValue.NullValue#INSTANCE} when an IR null
 * representation is required.
 *
 * <h2>Threading</h2>
 * Adapter implementations must be deterministic and safe for the engine's
 * documented invocation concurrency. They must not depend on thread-confined
 * mutable state, clocks, randomness, or external I/O.
 *
 * <h2>Lifecycle</h2>
 * Adapters own no database resources and have no lifecycle callbacks. Adapter
 * ID/version pairs are durable identity; replacing a version requires schema
 * migration rather than silent override.
 *
 * <h2>Extension rules</h2>
 * Implement {@link org.ozim.db.api.adapter.TypeAdapter} and register it through
 * the database builder. One executable version per adapter ID is allowed.
 * Encode/decode must round-trip canonically, must not expose managed graph edges,
 * and must honor the declared schema type and enum vocabulary.
 */
package org.ozim.db.api.adapter;
