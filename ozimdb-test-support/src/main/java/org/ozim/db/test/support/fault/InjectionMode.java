package org.ozim.db.test.support.fault;

/**
 * The injection modes of the deterministic durable-storage fault driver.
 *
 * <p>The modes distinguish what a reader may observe from what a crash image
 * may contain. A successful write is not a durability barrier, and a successful
 * atomic move provides atomic visibility rather than power-loss durability.</p>
 */
public enum InjectionMode {

    /** Fail or crash before the operation takes effect. */
    BEFORE,

    /** Let the operation take effect, then fail ambiguously. */
    AFTER,

    /** Stop the operation at a declared partial byte count. */
    PARTIAL,

    /** Terminate the process at the boundary without running cleanup paths. */
    CRASH
}
