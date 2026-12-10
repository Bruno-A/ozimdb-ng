package org.ozim.db.internal.storage.seam;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The internal checkpoint-control hook used by deterministic fixtures.
 *
 * <p>Checkpointing has no consumer API. <em>Checkpoint Publication Concurrency
 * and Retry</em> authorizes deterministic benchmark and test-support controls
 * that request checkpoints without becoming consumer API, and this process-global
 * hook is that control. It lives beside {@link DurableStorageInjection} for the
 * reason ADR 0014 records: the mutation-log fixture deliberately takes the
 * module name {@code ozimdb.internal.engine}, so a test-support dependency on
 * the engine would close a module cycle, while this package is already read by
 * both real consumers.</p>
 *
 * <p>A fixture installs one control before open, the engine attaches its
 * publisher, and production runs use the default cadence when no control is
 * installed.</p>
 */
public final class CheckpointControlInjection {

    /** The engine-side receiver of explicit checkpoint requests. */
    public interface Listener {

        /** Requests one checkpoint without mutating a transaction. */
        void requestCheckpoint();

        /** Waits for the requested publication and any coalesced follow-up. */
        void awaitCheckpoint();
    }

    /** One installed fixture control. */
    public static final class Control {

        private final long cadence;
        private final AtomicReference<Listener> listener = new AtomicReference<>();

        private Control(long cadence) {
            if (cadence < 1) {
                throw new IllegalArgumentException("The checkpoint cadence is positive");
            }
            this.cadence = cadence;
        }

        /** Returns the fixture cadence in committed transactions. */
        public long cadence() {
            return cadence;
        }

        /**
         * Attaches the publisher of one newly opened database.
         *
         * @param attached the publisher of the open database
         * @throws IllegalArgumentException when the listener is null
         * @throws IllegalStateException when a listener is already attached
         */
        public void attach(Listener attached) {
            Objects.requireNonNull(attached, "A checkpoint listener is required");
            if (!listener.compareAndSet(null, attached)) {
                throw new IllegalStateException("A checkpoint listener is already attached");
            }
        }

        /** Detaches a closing publisher. */
        public void detach(Listener attached) {
            listener.compareAndSet(attached, null);
        }

        /** Requests a checkpoint from the attached database. */
        public void request() {
            Listener attached = listener.get();
            if (attached == null) {
                throw new IllegalStateException("No database is attached to the checkpoint control");
            }
            attached.requestCheckpoint();
        }

        /** Waits for the attached database to finish checkpoint publication. */
        public void await() {
            Listener attached = listener.get();
            if (attached == null) {
                throw new IllegalStateException("No database is attached to the checkpoint control");
            }
            attached.awaitCheckpoint();
        }
    }

    private static final AtomicReference<Control> CURRENT = new AtomicReference<>();

    private CheckpointControlInjection() {
    }

    /** Installs one control and rejects accidental overlap between fixtures. */
    public static Control install(long cadence) {
        Control control = new Control(cadence);
        if (!CURRENT.compareAndSet(null, control)) {
            throw new IllegalStateException("A checkpoint control is already installed");
        }
        return control;
    }

    /** Returns the installed control, or {@code null} for production defaults. */
    public static Control current() {
        return CURRENT.get();
    }

    /** Clears exactly the installed control. */
    public static void clear(Control control) {
        Objects.requireNonNull(control, "A checkpoint control is required");
        if (!CURRENT.compareAndSet(control, null)) {
            throw new IllegalStateException("The checkpoint control is not installed");
        }
    }
}
