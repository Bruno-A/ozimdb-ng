/**
 * Internal bootstrap support shared with the engine implementation.
 *
 * <p>This package is not compatibility API. It is qualified-exported only to
 * {@code ozimdb.internal.engine}, so consumers neither name nor require it.
 * It holds the single engine service, the static platform preflight, the
 * API-mediated module-opening application, and the bridge through which the
 * engine reads and creates API values whose constructors and accessors stay
 * non-public.</p>
 *
 * <p>The scope is the engine bootstrap only. The null policy, threading, and
 * lifecycle rules of the public API apply to every type reachable from here:
 * the bootstrap is thread-confined to the opening thread, performs no
 * filesystem side effect before the platform preflight succeeds, and never
 * leaves a partially resolved provider behind. The extension rule is that the
 * engine provider is the only service, so a consumer adds no service
 * declaration of its own.</p>
 */
package org.ozim.db.api.internal;
