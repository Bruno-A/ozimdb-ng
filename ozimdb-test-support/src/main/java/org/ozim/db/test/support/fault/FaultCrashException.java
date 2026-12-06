package org.ozim.db.test.support.fault;

/**
 * The failure raised when a crash is injected inside the test process.
 *
 * <p>A crash boundary must not run the normal close, finally, unlock, or
 * cleanup paths. A subprocess harness replaces this failure with a real process
 * halt; an in-process test asserts the failure itself.</p>
 */
public class FaultCrashException extends RuntimeException {

    /**
     * Creates a crash failure for the given boundary.
     *
     * @param event the boundary at which the crash was injected
     */
    public FaultCrashException(FaultEvent event) {
        super("Injected crash at " + event);
    }
}
