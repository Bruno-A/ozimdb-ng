package org.ozim.db.internal.storage.publication;

import java.io.IOException;
import java.nio.file.Path;
import org.ozim.db.internal.storage.seam.DurableStorage;
import org.ozim.db.internal.storage.seam.DurableStorageOperationException;

/**
 * The fixed force/move/sync publication step shared by checkpoint and Manifest.
 *
 * <p>The order belongs to <em>Version 1 Storage Format Contract</em>: write a
 * same-directory temporary, force it, atomically move it to its target, then
 * synchronize the directory. There is no copy or delete fallback, and a failed
 * operation retains its temporary because recovery ignores and retains
 * temporaries instead of deleting them.</p>
 *
 * <p>A failure that proves it had no durable effect stays a known
 * {@code PUBLICATION_FAILED}; every other I/O failure is an ambiguous durable
 * outcome, as <em>Checkpoint Publication Concurrency and Retry</em> requires.</p>
 */
final class PublicationSequence {

    private PublicationSequence() {
    }

    static void publish(
            Path temporary,
            Path target,
            Path syncDirectory,
            byte[] content,
            DurableStorage storage,
            PublicationDetail detail) {
        try {
            storage.write(temporary, content, 0L);
        } catch (IOException exception) {
            throw failure(exception, detail, "The temporary publication write failed");
        }
        try {
            storage.force(temporary);
        } catch (IOException exception) {
            throw failure(exception, detail, "The temporary publication force is ambiguous");
        }
        try {
            storage.atomicMove(temporary, target);
        } catch (IOException exception) {
            throw failure(exception, detail, "The atomic publication move failed");
        }
        try {
            storage.syncDirectory(syncDirectory);
        } catch (IOException exception) {
            throw failure(exception, detail, "The publication directory synchronization is ambiguous");
        }
    }

    private static PublicationException failure(
            IOException exception, PublicationDetail detail, String message) {
        boolean knownNoEffect = exception instanceof DurableStorageOperationException operation
                && operation.hasKnownNoEffect();
        return new PublicationException(
                knownNoEffect ? PublicationFailure.PUBLICATION_FAILED : PublicationFailure.AMBIGUOUS_DURABLE_OUTCOME,
                message,
                detail,
                exception);
    }
}
