package org.ozim.db.test.support.fault;

import java.util.ArrayList;
import java.util.List;

/**
 * The collected records of the reached durable boundaries.
 *
 * <p>A recorder is the evidence a durable-core test keeps: it shows which
 * boundary was reached, what a reader could observe, which durable images a
 * crash may contain, and which operation was permitted next.</p>
 */
public final class FaultRecorder {

    private final List<FaultRecord> records = new ArrayList<>();

    /**
     * Records one reached boundary.
     *
     * @param record the record to keep
     */
    public void record(FaultRecord record) {
        if (record == null) {
            throw new IllegalArgumentException("Fault record cannot be null");
        }
        records.add(record);
    }

    /**
     * Returns every recorded boundary.
     *
     * @return an immutable list of records
     */
    public List<FaultRecord> records() {
        return List.copyOf(records);
    }

    /**
     * Returns the records of one boundary.
     *
     * @param event the boundary
     * @return an immutable list of records
     */
    public List<FaultRecord> records(FaultEvent event) {
        return records.stream().filter(record -> record.event() == event).toList();
    }

    /**
     * Tells whether any boundary was recorded.
     *
     * @return {@code true} when no record was kept
     */
    public boolean isEmpty() {
        return records.isEmpty();
    }
}
