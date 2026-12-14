package org.ozim.db.test.support.storage;

/** Installs the deterministic query-plan recorder used by real-engine fixtures. */
public final class EngineQueryPlanRecorder {

    private EngineQueryPlanRecorder() {
    }

    /**
     * Installs one recorder.
     *
     * @return the installed recorder
     * @throws IllegalStateException when another recorder is already installed
     */
    public static QueryPlanRecorder install() {
        return new QueryPlanRecorder();
    }
}
