package org.ozim.db.internal.storage.publication;

import java.io.IOException;
import java.nio.file.Path;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * The fixed force/move/sync publication step shared by the checkpoint and the
 * Manifest.
 *
 * <p>The temporary and its target live in the synchronized directory, so the
 * move is atomic within one filesystem. A failed operation retains the
 * temporary, because recovery ignores and retains temporaries instead of
 * deleting them.</p>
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
            storage.force(temporary);
            storage.atomicMove(temporary, target);
            storage.syncDirectory(syncDirectory);
        } catch (IOException exception) {
            throw new PublicationException(
                    PublicationFailure.AMBIGUOUS_DURABLE_OUTCOME,
                    "The publication could not be proved durable",
                    detail,
                    exception);
        }
    }
}
