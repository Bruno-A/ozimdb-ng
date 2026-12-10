package org.ozim.db.test.support.storage;

import org.ozim.db.internal.storage.seam.CheckpointControlInjection;

/** Installs the deterministic checkpoint control used by real-engine fixtures. */
public final class EngineCheckpointControl {

    private EngineCheckpointControl() {
    }

    /**
     * Installs one control.
     *
     * @param cadence the fixture cadence in committed transactions, at least one
     * @return the installed control
     * @throws IllegalArgumentException when the cadence is not positive
     * @throws IllegalStateException when another control is already installed
     */
    public static CheckpointControl install(long cadence) {
        return new CheckpointControl(CheckpointControlInjection.install(cadence));
    }
}
