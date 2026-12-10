package org.ozim.db.internal.storage.seam;

import java.io.IOException;

/** An I/O failure that can explicitly prove whether the operation had no effect. */
public final class DurableStorageOperationException extends IOException {

    private static final long serialVersionUID = 1L;

    private final boolean knownNoEffect;

    private DurableStorageOperationException(String message, boolean knownNoEffect) {
        super(message);
        this.knownNoEffect = knownNoEffect;
    }

    /** Creates a deterministic pre-effect failure. */
    public static DurableStorageOperationException knownNoEffect(String message) {
        return new DurableStorageOperationException(message, true);
    }

    /** Tells whether the failed operation provably changed nothing. */
    public boolean hasKnownNoEffect() {
        return knownNoEffect;
    }
}
