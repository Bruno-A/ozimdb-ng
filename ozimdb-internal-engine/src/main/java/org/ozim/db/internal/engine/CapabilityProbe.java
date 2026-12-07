package org.ozim.db.internal.engine;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;
import org.ozim.db.api.config.DurabilityProfile;
import org.ozim.db.internal.storage.publication.PublicationNames;
import org.ozim.db.internal.storage.seam.DurableStorage;

/**
 * The real filesystem capability probe.
 *
 * <p>It runs under the Directory Lease before any authoritative artifact exists
 * and proves the operations the durability contract depends on: a file write, an
 * explicit force, an atomic move that replaces an existing target, and a
 * directory synchronization. Probe residue uses recognized temporary names and
 * is removed only after the probe succeeds.</p>
 */
final class CapabilityProbe {

    private CapabilityProbe() {
    }

    /**
     * Runs the capability probe in a database directory.
     *
     * @param directory the database directory
     * @param storage the durable-storage seam
     * @param profile the durability profile
     * @throws org.ozim.db.api.exception.DurabilityException with {@code DURABILITY_UNSUPPORTED} when the filesystem
     *     cannot atomically replace an existing target, or {@code IO_ERROR} for any other environmental failure
     */
    static void run(Path directory, DurableStorage storage, DurabilityProfile profile) {
        UUID nonce = UUID.randomUUID();
        Path target = directory.resolve(PublicationNames.probeName(nonce));
        Path temporary = directory.resolve(PublicationNames.temporaryName(target.getFileName().toString(), UUID.randomUUID()));
        byte[] targetContent = ("probe-target-" + nonce).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        byte[] temporaryContent = ("probe-temporary-" + nonce).getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try {
            storage.write(target, targetContent, 0L);
            storage.write(temporary, temporaryContent, 0L);
            storage.force(temporary);
            storage.atomicMove(temporary, target);
            storage.syncDirectory(directory);
        } catch (AtomicMoveNotSupportedException exception) {
            throw EngineFailures.durabilityUnsupported(
                    profile, directory, "The filesystem cannot atomically replace an existing target", exception);
        } catch (IOException exception) {
            throw EngineFailures.ioError(profile, directory, "The durability capability probe failed", exception);
        }
        try {
            if (!Arrays.equals(temporaryContent, Files.readAllBytes(target))) {
                throw EngineFailures.publicationFailed(
                        profile, target, "The atomic move did not replace the probe target", null);
            }
            Files.delete(target);
            storage.syncDirectory(directory);
        } catch (IOException exception) {
            throw EngineFailures.ioError(profile, directory, "The probe residue could not be removed", exception);
        }
    }
}
