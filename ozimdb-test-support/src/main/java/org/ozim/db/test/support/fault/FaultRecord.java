package org.ozim.db.test.support.fault;

import java.util.List;

/**
 * The recorded outcome of one reached durable boundary.
 *
 * <p>A record keeps the visible filesystem state apart from the durable states
 * a crash image may contain, and names the next permitted operation so that a
 * test can assert the ordering contract rather than a single image.</p>
 *
 * @param event the reached boundary
 * @param mode the injected mode
 * @param point the artifact and offset involved
 * @param visibleState the state a reader may observe afterwards
 * @param durableStates the durable states a crash image may contain
 * @param expectedNextPermittedOperation the operation allowed after this boundary
 */
public record FaultRecord(
        FaultEvent event,
        InjectionMode mode,
        FaultPoint point,
        VisibleState visibleState,
        List<DurableState> durableStates,
        String expectedNextPermittedOperation) {

    /**
     * Creates a record with an immutable list of durable states.
     *
     * @param event the reached boundary
     * @param mode the injected mode
     * @param point the artifact and offset involved
     * @param visibleState the state a reader may observe afterwards
     * @param durableStates the durable states a crash image may contain
     * @param expectedNextPermittedOperation the operation allowed after this boundary
     */
    public FaultRecord {
        durableStates = durableStates == null ? List.of() : List.copyOf(durableStates);
    }
}
