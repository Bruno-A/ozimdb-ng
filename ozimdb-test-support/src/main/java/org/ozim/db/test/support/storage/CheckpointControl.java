package org.ozim.db.test.support.storage;

import org.ozim.db.internal.storage.seam.CheckpointControlInjection;

/** A deterministic checkpoint trigger and cadence control for fixtures. */
public final class CheckpointControl implements AutoCloseable {

    private final CheckpointControlInjection.Control delegate;
    private boolean closed;

    CheckpointControl(CheckpointControlInjection.Control delegate) {
        this.delegate = delegate;
    }

    /** Requests one checkpoint without adding consumer API to the database. */
    public void request() {
        requireOpen();
        delegate.request();
    }

    /** Waits for publication and any coalesced follow-up to finish. */
    public void await() {
        requireOpen();
        delegate.await();
    }

    /** Requests a checkpoint and waits for its terminal publication outcome. */
    public void requestAndAwait() {
        request();
        await();
    }

    /** Uninstalls this control. */
    @Override
    public void close() {
        if (!closed) {
            closed = true;
            CheckpointControlInjection.clear(delegate);
        }
    }

    private void requireOpen() {
        if (closed) {
            throw new IllegalStateException("The checkpoint control is closed");
        }
    }
}
